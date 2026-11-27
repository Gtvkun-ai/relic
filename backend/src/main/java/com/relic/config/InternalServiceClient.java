package com.relic.config;

import java.net.http.HttpClient;
import io.micrometer.core.instrument.MeterRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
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
    private final RemoteCallGuard guard;
    public InternalServiceClient(String url, String token) {
        this(url, token, RestClient.builder(), null, "test");
    }
    public InternalServiceClient(String url, String token, RestClient.Builder builder, MeterRegistry meters, String service) {
        requireToken(token);
        if (url.isBlank()) throw new IllegalArgumentException("Thiếu URL service nội bộ");
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = builder.baseUrl(url).requestFactory(factory).defaultHeader(HEADER, token).build();
        // 404 là kết quả nghiệp vụ bình thường; không làm mở circuit.
        guard = new RemoteCallGuard(service, meters,
            e -> e instanceof RestClientResponseException r && r.getStatusCode().value()==404,
            12, Duration.ofSeconds(20));
    }
    public static void requireToken(String token) {
        if (token == null || token.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalArgumentException("Service token cần ít nhất 32 byte");
    }
    public static boolean matches(String expected, String actual) {
        return actual != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
    public <T> T get(String path, Class<T> type, Object... args) {
        try { return guard.call(() -> nonNull(client.get().uri(path,args).retrieve().body(type))); }
        catch (RestClientException e) { throw translate(e); }
        catch (CallNotPermittedException | RemoteCallGuard.Rejected e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service phụ tạm thời không khả dụng");
        }
    }
    public <T> T patch(String path, Class<T> type, Object... args) {
        try { return guard.call(() -> nonNull(client.patch().uri(path,args).retrieve().body(type))); }
        catch (RestClientException e) { throw translate(e); }
        catch (CallNotPermittedException | RemoteCallGuard.Rejected e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service phụ tạm thời không khả dụng");
        }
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
