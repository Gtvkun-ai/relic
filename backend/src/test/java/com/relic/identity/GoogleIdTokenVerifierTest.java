package com.relic.identity;

import com.relic.identity.application.GoogleIdTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Google's signature/time validations are handled by the real Nimbus decoder configuration.
 * These tests cover RELIC's additional, security-critical identity claim checks.
 */
class GoogleIdTokenVerifierTest {
    private final JwtDecoder decoder = mock(JwtDecoder.class);
    private final GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier(decoder, "relic-client-id");

    @Test
    void acceptsVerifiedGoogleIdentityIssuedForOurClient() {
        when(decoder.decode("good")).thenReturn(token("https://accounts.google.com", "relic-client-id", true));

        var account = verifier.verify("good");
        assertThat(account.subject()).isEqualTo("google-sub-0001");
        assertThat(account.email()).isEqualTo("collector@gmail.com");
    }

    @Test
    void rejectsWrongAudience() {
        when(decoder.decode("wrong-audience")).thenReturn(token("https://accounts.google.com", "attacker-client", true));
        assertThatThrownBy(() -> verifier.verify("wrong-audience"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void rejectsWrongAuthorizedParty() {
        var jwt = Jwt.withTokenValue("bad-azp")
                .header("alg", "RS256")
                .issuer("https://accounts.google.com")
                .subject("google-sub-0001")
                .audience(List.of("relic-client-id"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(600))
                .claim("email", "collector@gmail.com")
                .claim("email_verified", true)
                .claim("azp", "different-client-id")
                .build();
        when(decoder.decode("bad-azp")).thenReturn(jwt);
        assertThatThrownBy(() -> verifier.verify("bad-azp"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void rejectsWrongIssuer() {
        when(decoder.decode("wrong-issuer")).thenReturn(token("https://evil.invalid", "relic-client-id", true));
        assertThatThrownBy(() -> verifier.verify("wrong-issuer"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void rejectsUnverifiedEmail() {
        when(decoder.decode("not-verified")).thenReturn(token("https://accounts.google.com", "relic-client-id", false));
        assertThatThrownBy(() -> verifier.verify("not-verified"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void rejectsInvalidSignatureOrExpiredTokenReportedByDecoder() {
        when(decoder.decode("bad-token")).thenThrow(new JwtException("Invalid signature"));
        assertThatThrownBy(() -> verifier.verify("bad-token"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void refusesLoginWhenBackendIsNotConfigured() {
        var unconfigured = new GoogleIdTokenVerifier(decoder, "");
        assertThatThrownBy(() -> unconfigured.verify("any"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503");
    }

    private static Jwt token(String issuer, String audience, boolean verified) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer(issuer)
                .subject("google-sub-0001")
                .audience(List.of(audience))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(600))
                .claim("email", "collector@gmail.com")
                .claim("email_verified", verified)
                .build();
    }
}
