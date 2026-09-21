package com.relic.identity.application;

import com.relic.identity.domain.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Chỉ chịu trách nhiệm phát access token ngắn hạn.
 *
 * <p>V3 chưa thêm refresh token: tránh kéo persistence/revocation phức tạp vào trước khi
 * Cart/Order có nhu cầu session dài hạn thật. Access token mặc định sống 15 phút.</p>
 */
@Service
public class JwtTokenService {

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final Duration accessTokenTtl;

    public JwtTokenService(
            JwtEncoder jwtEncoder,
            @Value("${relic.security.jwt.issuer:relic-backend}") String issuer,
            @Value("${relic.security.jwt.access-token-ttl:PT15M}") String accessTokenTtl
    ) {
        this.jwtEncoder = jwtEncoder;
        this.issuer = issuer;
        this.accessTokenTtl = Duration.parse(accessTokenTtl);
    }

    public IssuedToken issue(UserAccount account) {
        var now = Instant.now();
        var expiresAt = now.plus(accessTokenTtl);
        var roles = account.getRoles().stream().map(Enum::name).sorted().toList();

        var claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(expiresAt)
                // subject là UUID ổn định; email có thể đổi trong tương lai.
                .subject(account.getId().toString())
                .claim("email", account.getEmail())
                .claim("roles", roles)
                .build();

        var header = JwsHeader.with(MacAlgorithm.HS256)
                .type("JWT")
                .build();

        var jwt = jwtEncoder.encode(JwtEncoderParameters.from(header, claims));
        return new IssuedToken(jwt.getTokenValue(), accessTokenTtl.toSeconds());
    }

    public record IssuedToken(String value, long expiresInSeconds) {
    }
}
