package com.relicworker.notification.application;

import com.relicworker.security.ServiceToken;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;

@Component
@Profile("notification")
public class RemoteEmailDirectory implements IdentityEmailDirectory {
    private final RestClient core;
    public RemoteEmailDirectory(@Value("${RELIC_CORE_URL}") String url,ServiceToken token, RestClient.Builder builder) {
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        core=builder.baseUrl(url).requestFactory(factory).defaultHeader(ServiceToken.HEADER,token.value()).build();
    }
    public record Address(String email) {}
    public Optional<String> activeEmail(UUID id) {
        // 404 = user không active; lỗi mạng/401 = lỗi tạm thời, không giả làm user không tồn tại.
        try {
            var body=core.get().uri("/internal/v1/notification/email/{id}",id).retrieve().body(Address.class);
            if (body==null || body.email()==null) throw new IllegalStateException("Core trả email rỗng");
            return Optional.of(body.email());
        } catch (HttpClientErrorException.NotFound notFound) { return Optional.empty(); }
    }
}
