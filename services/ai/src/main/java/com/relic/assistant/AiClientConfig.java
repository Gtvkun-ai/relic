package com.relic.assistant;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Dựng sẵn RestClient cấu hình transport cho GeminiRankClient: baseUrl + connect-timeout ~2s,
 * read-timeout mỗi request ~6s. Tách khỏi constructor GeminiRankClient để test tiêm được
 * RestClient gắn MockRestServiceServer mà không bị ghi đè requestFactory.
 */
@Configuration
class AiClientConfig {

    @Bean
    RestClient geminiRestClient(
            @Value("${relic.ai.base-url:https://generativelanguage.googleapis.com/v1beta/openai}") String baseUrl) {
        // Connect-timeout ~2s. Read-timeout 10s/call: Gemini 2.5 Flash tiêu thời gian cho
        // reasoning trước khi trả text nên cần rộng hơn 6s, vẫn nằm trong TOTAL_BUDGET 13s.
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        // Đảm bảo baseUrl kết thúc bằng "/" để URI tương đối "chat/completions" nối đúng
        // thành .../v1beta/openai/chat/completions (RestClient nối path, không tự chèn "/").
        String normalized = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        // Không đặt defaultHeader Authorization: gắn theo key xoay vòng từng request.
        return RestClient.builder().baseUrl(normalized).requestFactory(factory).build();
    }
}
