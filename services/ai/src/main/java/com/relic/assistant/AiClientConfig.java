package com.relic.assistant;

import com.openai.core.Timeout;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Dựng pool Spring AI {@link OpenAiChatModel} / {@link ChatClient} theo từng API key.
 * Mỗi key gắn một {@link ChatClient} riêng (cache trong phiên để tái dùng connection pool),
 * trỏ tới endpoint Gemini tương thích OpenAI, tắt thinking ({@code reasoning_effort=none}),
 * đặt connect-timeout 2s, read/request-timeout 10s và {@code maxRetries=0} để {@link GeminiRankClient}
 * tự xoay key theo {@link KeyRotator}.
 */
@Configuration
class AiClientConfig {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    // Read/request-timeout 10s/call, vẫn nằm trong TOTAL_BUDGET 13s (< 16s của frontend).
    static final Duration CALL_TIMEOUT = Duration.ofSeconds(10);
    private static final double TEMPERATURE = 0.1;
    private static final int MAX_TOKENS = 512;
    // Tắt "thinking" của Gemini 2.5: tác vụ chỉ là chọn vài ID, không cần suy luận sâu.
    // Có reasoning thì Flash chậm 5-14s và nuốt token; tắt đi còn ~1s, trả text ngay.
    private static final String REASONING_EFFORT = "none";

    @FunctionalInterface
    interface ChatClientFactory {
        ChatClient forKey(String apiKey);
    }

    @Bean
    ChatClientFactory geminiChatClientFactory(
            @Value("${relic.ai.base-url:https://generativelanguage.googleapis.com/v1beta/openai}") String baseUrl,
            @Value("${relic.ai.model:gemini-2.5-flash}") String model,
            ObjectProvider<ObservationRegistry> observationRegistryProvider,
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        ObservationRegistry observationRegistry = observationRegistryProvider.getIfUnique(() -> ObservationRegistry.NOOP);
        MeterRegistry meterRegistry = meterRegistryProvider.getIfUnique();
        return createFactory(baseUrl, model, observationRegistry, meterRegistry);
    }

    static ChatClientFactory createFactory(
            String baseUrl,
            String model,
            ObservationRegistry observationRegistry,
            MeterRegistry meterRegistry) {
        // OpenAI Java SDK nối "/chat/completions" sau baseUrl nên bỏ "/" cuối nếu có.
        String normalizedBaseUrl = stripTrailingSlash(baseUrl);
        var cache = new ConcurrentHashMap<String, ChatClient>();
        Timeout httpTimeout = Timeout.builder()
                .connect(CONNECT_TIMEOUT)
                .read(CALL_TIMEOUT)
                .write(CALL_TIMEOUT)
                .request(CALL_TIMEOUT)
                .build();

        return apiKey -> cache.computeIfAbsent(apiKey, key -> {
            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .baseUrl(normalizedBaseUrl)
                    .apiKey(key)
                    .model(model)
                    .temperature(TEMPERATURE)
                    .maxTokens(MAX_TOKENS)
                    .reasoningEffort(REASONING_EFFORT)
                    .timeout(CALL_TIMEOUT)
                    // Tắt retry nội bộ của OpenAI SDK để GeminiRankClient chủ động xoay key ngay khi 429
                    // và backoff/xoay key có kiểm soát khi 5xx.
                    .maxRetries(0)
                    .build();

            OpenAiChatModel.Builder modelBuilder = OpenAiChatModel.builder()
                    .options(options)
                    .observationRegistry(observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP)
                    .httpClientBuilderCustomizer(http -> http.timeout(httpTimeout));
            if (meterRegistry != null) {
                modelBuilder.meterRegistry(meterRegistry);
            }

            OpenAiChatModel chatModel = modelBuilder.build();
            return ChatClient.builder(chatModel).build();
        });
    }

    private static String stripTrailingSlash(String url) {
        String trimmed = url == null ? "" : url.strip();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
