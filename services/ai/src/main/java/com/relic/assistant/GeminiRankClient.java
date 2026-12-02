package com.relic.assistant;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import java.time.Duration;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.template.NoOpTemplateRenderer;
import org.springframework.ai.template.TemplateRenderer;
import org.springframework.stereotype.Component;

/**
 * Gọi model Gemini qua Spring AI {@link ChatClient} (tương thích OpenAI), xoay nhiều API key
 * và chịu lỗi. Giữ nguyên định dạng prompt/response mà {@link AiRanker}/{@link SelectionParser}
 * đang dùng: nhận 2 prompt (system + user), trả về đúng chuỗi content của message trợ lý.
 */
@Component
class GeminiRankClient {
    // Ngân sách thời gian cho cả chuỗi thử; nhỏ hơn AbortSignal.timeout(16000) của frontend,
    // để kịp rơi về FILTER thay vì để frontend/backend tự timeout.
    private static final Duration TOTAL_BUDGET = Duration.ofSeconds(13);
    // Backoff ngắn cho 5xx trên cùng một key: ~300ms rồi ~800ms (tối đa 2 lần).
    private static final long[] BACKOFF_MS = {300L, 800L};
    // Không parse cú pháp StringTemplate ({...}) trong prompt người dùng / mô tả vật phẩm.
    private static final TemplateRenderer NO_OP_TEMPLATE_RENDERER = new NoOpTemplateRenderer();

    private final AiClientConfig.ChatClientFactory chatClients;
    private final KeyRotator keys;

    GeminiRankClient(AiClientConfig.ChatClientFactory chatClients, KeyRotator keys) {
        this.chatClients = chatClients;
        this.keys = keys;
    }

    /** RuntimeException báo hết key/hết budget để AiController rơi về 503 → backend trả FILTER. */
    static final class AiUnavailableException extends RuntimeException {
        AiUnavailableException(String message) { super(message); }
    }

    /**
     * Gọi model qua Spring AI {@link ChatClient} với system/user prompt, xoay key và phân loại lỗi:
     * 429 → xoay key ngay; 5xx → backoff tối đa 2 lần trên cùng key rồi xoay key; 401/403 → loại key.
     * Hết key hoặc hết budget → ném {@link AiUnavailableException} (KHÔNG rò lỗi lạ ra controller).
     */
    String complete(String systemPrompt, String userPrompt) {
        long deadline = System.nanoTime() + TOTAL_BUDGET.toNanos();
        List<String> active = keys.activeKeysSnapshot();
        if (active.isEmpty()) throw new AiUnavailableException("Không còn API key khả dụng");

        for (String key : active) {
            if (System.nanoTime() > deadline) break;
            // 5xx: thử lại trên cùng key với backoff ngắn; các lỗi khác thoát vòng này ngay.
            for (int attempt = 0; attempt <= BACKOFF_MS.length; attempt++) {
                if (System.nanoTime() > deadline) break;
                Outcome outcome = callOnce(systemPrompt, userPrompt, key);
                if (outcome.content != null) {
                    keys.markSuccess(key);
                    return outcome.content;
                }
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

    private Outcome callOnce(String systemPrompt, String userPrompt, String key) {
        try {
            ChatClient client = chatClients.forKey(key);
            String content = client.prompt()
                    .templateRenderer(NO_OP_TEMPLATE_RENDERER)
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();
            return content != null && !content.isBlank() ? Outcome.ok(content) : Outcome.of(Kind.TRANSIENT);
        } catch (RuntimeException ex) {
            return Outcome.of(classify(ex));
        }
    }

    private static Kind classify(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof OpenAIServiceException serviceEx) {
                int status = serviceEx.statusCode();
                if (status == 429) return Kind.RATE_LIMIT;
                if (status == 401 || status == 403) return Kind.BAD_KEY;
                if (status >= 500 && status < 600) return Kind.SERVER_ERROR;
                return Kind.TRANSIENT;
            }
            if (t instanceof OpenAIIoException) {
                // Timeout đọc / lỗi kết nối: coi như lỗi tạm, xoay sang key kế.
                return Kind.TRANSIENT;
            }
        }
        // Parse body hỏng hoặc lỗi khác: lỗi tạm.
        return Kind.TRANSIENT;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
