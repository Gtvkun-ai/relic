package com.relicworker.security;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public final class ServiceToken {
    public static final String HEADER="X-Relic-Service-Token";
    private final String token;
    public ServiceToken(@Value("${RELIC_SERVICE_TOKEN}") String token) {
        if (token.getBytes(StandardCharsets.UTF_8).length<32) throw new IllegalArgumentException("Service token cần >=32 byte");
        this.token=token;
    }
    public String value() { return token; }
    public boolean accepts(String supplied) {
        return supplied!=null && MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8));
    }
}
