package com.relic.config;

import java.net.http.HttpClient;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** V16: HTTP nội bộ có timeout ngắn; không retry đồng bộ trong request của khách. */
public final class InternalServiceClient {
    public static final String HEADER = "X-Relic-Service-Token";
    private final RestClient client;
    public InternalServiceClient(String url, String token) {
        requireToken(token);
        if (url.isBlank()) throw new IllegalArgumentException("Thiếu URL service nội bộ");
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(url).requestFactory(factory).defaultHeader(HEADER, token).build();
    }
    public static void requireToken(String token) {
        if (token == null || token.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalArgumentException("Service token cần ít nhất 32 byte");
    }
    public static boolean matches(String expected, String actual) {
        return actual != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
    public <T> T get(String path, Class<T> type, Object... args) {
        try { return nonNull(client.get().uri(path,args).retrieve().body(type)); }
        catch (RestClientException e) { throw translate(e); }
    }
    public <T> T patch(String path, Class<T> type, Object... args) {
        try { return nonNull(client.patch().uri(path,args).retrieve().body(type)); }
        catch (RestClientException e) { throw translate(e); }
    }
    private static <T> T nonNull(T body) {
        if (body == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service trả dữ liệu rỗng");
        return body;
    }
    private static ResponseStatusException translate(RestClientException e) {
        if (e instanceof RestClientResponseException r && r.getStatusCode().value()==404)
            return new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy dữ liệu");
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service phụ tạm thời không khả dụng");
    }
}
