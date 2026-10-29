package com.relic.identity.application;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/** Verifies a Google Identity Services ID token, NOT a RELIC JWT or Google access token. */
@Component
public class GoogleIdTokenVerifier {

    private static final Set<String> GOOGLE_ISSUERS = Set.of(
            "https://accounts.google.com", "accounts.google.com");
    private final JwtDecoder googleDecoder;
    private final String clientId;

    public GoogleIdTokenVerifier(
            @Qualifier("googleIdTokenDecoder") JwtDecoder googleDecoder,
            @Value("${relic.identity.google.client-id:}") String clientId
    ) {
        this.googleDecoder = googleDecoder;
        this.clientId = clientId;
    }

    public VerifiedGoogleAccount verify(String idToken) {
        if (clientId == null || clientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Google Login is not configured on the server");
        }
        if (idToken == null || idToken.isBlank() || idToken.length() > 16000) {
            throw new BadCredentialsException("Invalid Google ID token");
        }
        try {
            // Nimbus verifies Google's RS256 signature against Google's current public JWKs.
            // The decoder also validates exp/nbf; the separate RELIC JWT decoder is unchanged.
            Jwt jwt = googleDecoder.decode(idToken);
            String issuer = jwt.getIssuer() == null ? null : jwt.getIssuer().toString();
            String subject = jwt.getSubject();
            String email = jwt.getClaimAsString("email");
            Object verified = jwt.getClaims().get("email_verified");
            if (!GOOGLE_ISSUERS.contains(issuer)
                    || jwt.getAudience() == null || !jwt.getAudience().contains(clientId)
                    // If Google specifies the authorized party, it must be our client too.
                    || (jwt.hasClaim("azp") && !clientId.equals(jwt.getClaimAsString("azp")))
                    || subject == null || subject.isBlank()
                    || subject.length() > 255
                    || email == null || email.isBlank() || email.length() > 320
                    || !email.contains("@")
                    || !Boolean.TRUE.equals(verified)) {
                throw new BadCredentialsException("Invalid Google ID token");
            }
            return new VerifiedGoogleAccount(subject, email);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BadCredentialsException("Invalid Google ID token", ex);
        }
    }

    public record VerifiedGoogleAccount(String subject, String email) { }
}
