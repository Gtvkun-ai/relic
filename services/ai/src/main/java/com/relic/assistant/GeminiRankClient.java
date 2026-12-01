package com.relic.assistant;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Gọi HTTP trực tiếp tới endpoint Gemini tương thích OpenAI, xoay nhiều API key và chịu lỗi.
 * Giữ nguyên định dạng prompt/response mà AiRanker/SelectionParser đang dùng: nhận 2 prompt
 * (system + user), trả về đúng chuỗi content của message trợ lý.
 */
@Component
class GeminiRankClient {
    // Ngân sách thời gian cho cả chuỗi thử; nhỏ hơn read-timeout 12s của backend→service và
    // AbortSignal.timeout(16000) của frontend, để kịp rơi về FILTER thay vì để backend tự timeout.
    private static final Duration TOTAL_BUDGET = Duration.ofSeconds(13);
    // Backoff ngắn cho 5xx trên cùng một key: ~300ms rồi ~800ms (tối đa 2 lần).
    private static final long[] BACKOFF_MS = {300L, 800L};

    private final RestClient http;
    private final KeyRotator keys;
    private final String model;

    GeminiRankClient(RestClient http,
                     KeyRotator keys,
                     @Value("${relic.ai.model:gemma-3-27b-it}") String model) {
        // RestClient đã cấu hình baseUrl + timeout ở AiClientConfig; chỉ gắn Authorization theo key xoay từng request.
        this.http = http;
        this.keys = keys;
        this.model = model;
    }

    /** RuntimeException báo hết key/hết budget để AiController rơi về 503 → backend trả FILTER. */
    static final class AiUnavailableException extends RuntimeException {
        AiUnavailableException(String message) { super(message); }
    }

    /**
     * Gọi model với system/user prompt, xoay key và phân loại lỗi theo yêu cầu đã chốt:
     * 429 → xoay key ngay; 5xx → backoff tối đa 2 lần trên cùng key rồi xoay key; 401/403 → loại key.
     * Hết key hoặc hết budget → ném AiUnavailableException (KHÔNG rò lỗi lạ ra controller).
     */
    String complete(String systemPrompt, String userPrompt) {
        long deadline = System.nanoTime() + TOTAL_BUDGET.toNanos();
        List<String> active = keys.activeKeysSnapshot();
        if (active.isEmpty()) throw new AiUnavailableException("Không còn API key khả dụng");
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", 0.1,
                // Tắt "thinking" của Gemini 2.5: tác vụ chỉ là chọn vài ID, không cần suy luận sâu.
                // Có reasoning thì Flash chậm 5-14s và nuốt token; tắt đi còn ~1s, trả text ngay.
                "reasoning_effort", "none",
                "max_tokens", 512,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)));

        for (String key : active) {
            if (System.nanoTime() > deadline) break;
            // 5xx: thử lại trên cùng key với backoff ngắn; các lỗi khác thoát vòng này ngay.
            for (int attempt = 0; attempt <= BACKOFF_MS.length; attempt++) {
                if (System.nanoTime() > deadline) break;
                Outcome outcome = callOnce(body, key);
                if (outcome.content != null) { keys.markSuccess(key); return outcome.content; }
                if (outcome.kind == Kind.SERVER_ERROR) {
                    if (attempt < BACKOFF_MS.length) {
                        long wait = BACKOFF_MS[attempt];
                        if (System.nanoTime() + Duration.ofMillis(wait).toNanos() > deadline) break;
                        sleep(wait);
                        continue; // thử lại cùng key
                    }
                    keys.markServerError(key); // đã hết lần retry cho 5xx → xoay key
                } else if (outcome.kind == Kind.BAD_KEY) {
                    keys.markBadKey(key); // 401/403 → loại key khỏi phiên
                }
                break; // 429 / lỗi tạm / đã hết retry 5xx → chuyển sang key kế
            }
        }
        throw new AiUnavailableException("Tất cả API key đều lỗi hoặc hết thời gian");
    }

    private enum Kind { OK, RATE_LIMIT, SERVER_ERROR, BAD_KEY, TRANSIENT }

    private record Outcome(Kind kind, String content) {
        static Outcome ok(String content) { return new Outcome(Kind.OK, content); }
        static Outcome of(Kind kind) { return new Outcome(kind, null); }
    }

    @SuppressWarnings("unchecked")
    private Outcome callOnce(Map<String, Object> body, String key) {
        try {
            // baseUrl kết thúc bằng /v1beta/openai nên URI phải là "chat/completions" (KHÔNG có "/" đầu).
            // Để handler mặc định ném RestClientResponseException khi 4xx/5xx; phân loại ở catch.
            Map<String, Object> resp = http.post()
                    .uri("chat/completions")
                    .header("Authorization", "Bearer " + key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            String content = extractContent(resp);
            return content != null ? Outcome.ok(content) : Outcome.of(Kind.TRANSIENT);
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 429) return Outcome.of(Kind.RATE_LIMIT);
            if (status == 401 || status == 403) return Outcome.of(Kind.BAD_KEY);
            if (ex.getStatusCode().is5xxServerError()) return Outcome.of(Kind.SERVER_ERROR);
            return Outcome.of(Kind.TRANSIENT);
        } catch (org.springframework.web.client.ResourceAccessException ex) {
            // Timeout đọc / lỗi kết nối: coi như lỗi tạm, xoay sang key kế.
            return Outcome.of(Kind.TRANSIENT);
        } catch (RuntimeException ex) {
            // Parse body hỏng hoặc lỗi khác: lỗi tạm.
            return Outcome.of(Kind.TRANSIENT);
        }
    }

    @SuppressWarnings("unchecked")
    private static String extractContent(Map<String, Object> resp) {
        if (resp == null) return null;
        Object choices = resp.get("choices");
        if (!(choices instanceof List<?> list) || list.isEmpty()) return null;
        if (!(list.get(0) instanceof Map<?, ?> first)) return null;
        Object message = first.get("message");
        if (!(message instanceof Map<?, ?> msg)) return null;
        Object content = msg.get("content");
        return content instanceof String s ? s : null;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
