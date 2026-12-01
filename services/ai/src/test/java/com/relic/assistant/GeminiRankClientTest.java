package com.relic.assistant;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Kiểm chứng bộ xoay key + phân loại lỗi của GeminiRankClient bằng MockRestServiceServer
 * (KHÔNG gọi Gemini thật). Mỗi test tự dựng KeyRotator với danh sách key cố định.
 */
class GeminiRankClientTest {
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/openai";
    private static final String OK_BODY = """
            {"choices":[{"message":{"role":"assistant","content":"NONE"}}]}""";

    /** Dựng client gắn MockRestServiceServer vào RestClient.Builder; trả cả server để set kỳ vọng. */
    private record Harness(GeminiRankClient client, MockRestServiceServer server) {}

    private Harness harness(String keysCsv) {
        var builder = RestClient.builder().baseUrl(BASE + "/");
        var server = MockRestServiceServer.bindTo(builder).build();
        var rotator = new KeyRotator(keysCsv, "");
        var client = new GeminiRankClient(builder.build(), rotator, "gemma-3-27b-it");
        return new Harness(client, server);
    }

    @Test void rateLimitRotatesToNextKeyImmediately() {
        var h = harness("k1,k2");
        // key#1 (lượt đầu dùng k1): 429 → xoay sang k2 trả 200. Không backoff, chỉ 1 lần mỗi key.
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k1"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k2"))
                .andRespond(withSuccess(OK_BODY, MediaType.APPLICATION_JSON));

        assertThat(h.client().complete("sys", "usr")).isEqualTo("NONE");
        h.server().verify();
    }

    @Test void serverErrorRetriesSameKeyThenRotates() {
        var h = harness("k1,k2");
        // k1: 503 ba lần (1 lần đầu + 2 lần backoff) rồi xoay sang k2 trả 200.
        h.server().expect(ExpectedCount.times(3), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k1"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k2"))
                .andRespond(withSuccess(OK_BODY, MediaType.APPLICATION_JSON));

        assertThat(h.client().complete("sys", "usr")).isEqualTo("NONE");
        h.server().verify();
    }

    @Test void unauthorizedKeyIsDroppedFromSession() {
        var h = harness("k1,k2");
        // Lượt 1: k1 trả 401 → loại k1; k2 trả 200.
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k2"))
                .andRespond(withSuccess(OK_BODY, MediaType.APPLICATION_JSON));
        assertThat(h.client().complete("sys", "usr")).isEqualTo("NONE");
        h.server().verify();

        // Lượt 2: k1 đã bị loại khỏi phiên → chỉ còn k2 được gọi (không gọi lại k1).
        h.server().reset();
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k2"))
                .andRespond(withSuccess(OK_BODY, MediaType.APPLICATION_JSON));
        assertThat(h.client().complete("sys", "usr")).isEqualTo("NONE");
        h.server().verify();
    }

    @Test void allKeysFailingThrowsAiUnavailable() {
        var h = harness("k1,k2");
        // Cả hai key đều 401 → hết key → ném AiUnavailableException (KHÔNG rò lỗi lạ).
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        h.server().expect(ExpectedCount.once(), requestTo(BASE + "/chat/completions"))
                .andExpect(header("Authorization", "Bearer k2"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> h.client().complete("sys", "usr"))
                .isInstanceOf(GeminiRankClient.AiUnavailableException.class);
        h.server().verify();
    }

    @Test void noConfiguredKeysThrowsAiUnavailable() {
        var h = harness(""); // RELIC_AI_KEYS trống và OPENAI_API_KEY trống → không có key
        assertThatThrownBy(() -> h.client().complete("sys", "usr"))
                .isInstanceOf(GeminiRankClient.AiUnavailableException.class);
    }
}
