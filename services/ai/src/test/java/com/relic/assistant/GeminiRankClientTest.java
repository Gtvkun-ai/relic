package com.relic.assistant;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng bộ xoay key + phân loại lỗi của {@link GeminiRankClient} đi qua Spring AI
 * {@code OpenAiChatModel}/{@code ChatClient} thật, trỏ vào mock HTTP server cục bộ
 * (KHÔNG gọi Gemini thật).
 */
class GeminiRankClientTest {
    private static final String MODEL = "gemini-2.5-flash";
    private static final String OK_BODY = """
            {
              "id": "chatcmpl-test",
              "object": "chat.completion",
              "created": 1700000000,
              "model": "gemini-2.5-flash",
              "choices": [
                {
                  "index": 0,
                  "message": { "role": "assistant", "content": "NONE" },
                  "finish_reason": "stop"
                }
              ]
            }""";
    private static final String ERROR_BODY = """
            {"error":{"message":"mock error","type":"api_error"}}""";

    private record StubResponse(int status, String body) {}
    private record RecordedRequest(String path, String authorization, String body) {}

    private HttpServer server;
    private String baseUrl;
    private final Queue<StubResponse> responses = new ConcurrentLinkedQueue<>();
    private final List<RecordedRequest> recorded = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startMockServer() throws IOException {
        responses.clear();
        recorded.clear();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/openai/chat/completions", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recorded.add(new RecordedRequest(exchange.getRequestURI().getPath(), auth, reqBody));

            StubResponse next = responses.poll();
            int status = next != null ? next.status() : 500;
            byte[] bytes = (next != null ? next.body() : ERROR_BODY).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/openai";
    }

    @AfterEach
    void stopMockServer() {
        if (server != null) server.stop(0);
    }

    private GeminiRankClient newClient(String keysCsv) {
        var factory = AiClientConfig.createFactory(baseUrl, MODEL, ObservationRegistry.NOOP, null);
        var rotator = new KeyRotator(keysCsv, "");
        return new GeminiRankClient(factory, rotator);
    }

    @Test
    void rateLimitRotatesToNextKeyImmediately() {
        var client = newClient("k1,k2");
        // key#1 (lượt đầu dùng k1): 429 → xoay sang k2 trả 200. Không backoff, chỉ 1 lần mỗi key.
        responses.add(new StubResponse(429, ERROR_BODY));
        responses.add(new StubResponse(200, OK_BODY));

        assertThat(client.complete("sys", "usr")).isEqualTo("NONE");
        assertThat(recorded).extracting(RecordedRequest::authorization)
                .containsExactly("Bearer k1", "Bearer k2");
        // Xác nhận Spring AI gửi đúng đường dẫn + tham số tắt thinking (reasoning_effort=none).
        RecordedRequest first = recorded.get(0);
        assertThat(first.path()).isEqualTo("/v1beta/openai/chat/completions");
        assertThat(first.body())
                .contains("\"model\":\"gemini-2.5-flash\"")
                .contains("\"reasoning_effort\":\"none\"")
                .contains("\"temperature\":0.1")
                .contains("\"max_tokens\":512")
                .contains("sys")
                .contains("usr");
    }

    @Test
    void serverErrorRetriesSameKeyThenRotates() {
        var client = newClient("k1,k2");
        // k1: 503 ba lần (1 lần đầu + 2 lần backoff) rồi xoay sang k2 trả 200.
        responses.add(new StubResponse(503, ERROR_BODY));
        responses.add(new StubResponse(503, ERROR_BODY));
        responses.add(new StubResponse(503, ERROR_BODY));
        responses.add(new StubResponse(200, OK_BODY));

        assertThat(client.complete("sys", "usr")).isEqualTo("NONE");
        assertThat(recorded).extracting(RecordedRequest::authorization)
                .containsExactly("Bearer k1", "Bearer k1", "Bearer k1", "Bearer k2");
    }

    @Test
    void unauthorizedKeyIsDroppedFromSession() {
        var client = newClient("k1,k2");
        // Lượt 1: k1 trả 401 → loại k1; k2 trả 200.
        responses.add(new StubResponse(401, ERROR_BODY));
        responses.add(new StubResponse(200, OK_BODY));
        assertThat(client.complete("sys", "usr")).isEqualTo("NONE");
        assertThat(recorded).extracting(RecordedRequest::authorization)
                .containsExactly("Bearer k1", "Bearer k2");

        // Lượt 2: k1 đã bị loại khỏi phiên → chỉ còn k2 được gọi (không gọi lại k1).
        recorded.clear();
        responses.add(new StubResponse(200, OK_BODY));
        assertThat(client.complete("sys", "usr")).isEqualTo("NONE");
        assertThat(recorded).extracting(RecordedRequest::authorization)
                .containsExactly("Bearer k2");
    }

    @Test
    void allKeysFailingThrowsAiUnavailable() {
        var client = newClient("k1,k2");
        // Cả hai key đều 401/403 → hết key → ném AiUnavailableException (KHÔNG rò lỗi lạ).
        responses.add(new StubResponse(401, ERROR_BODY));
        responses.add(new StubResponse(403, ERROR_BODY));

        assertThatThrownBy(() -> client.complete("sys", "usr"))
                .isInstanceOf(GeminiRankClient.AiUnavailableException.class);
        assertThat(recorded).extracting(RecordedRequest::authorization)
                .containsExactly("Bearer k1", "Bearer k2");
    }

    @Test
    void noConfiguredKeysThrowsAiUnavailable() {
        var client = newClient(""); // RELIC_AI_KEYS trống và OPENAI_API_KEY trống → không có key
        assertThatThrownBy(() -> client.complete("sys", "usr"))
                .isInstanceOf(GeminiRankClient.AiUnavailableException.class);
        assertThat(recorded).isEmpty();
    }

    @Test
    void curlyBracesInUserPromptAreNotParsedAsTemplates() {
        var client = newClient("k1");
        responses.add(new StubResponse(200, OK_BODY));

        assertThat(client.complete("sys", "Tìm tượng {limited: true}")).isEqualTo("NONE");
        assertThat(recorded).hasSize(1);
        assertThat(recorded.get(0).body()).contains("{limited: true}");
    }
}
