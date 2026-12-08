package com.relic.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigJwtSecretTest {

    private static final String STRONG_SECRET = "a-strong-overridden-production-secret-key-2026!!";

    @Test
    void localProfileWithDevDefaultReturnsKey() {
        assertThat(SecurityConfig.buildJwtSecretKey(
                SecurityConfig.DEV_DEFAULT_JWT_SECRET, new String[]{"local"})).isNotNull();
    }

    @Test
    void testProfileWithDevDefaultReturnsKey() {
        assertThat(SecurityConfig.buildJwtSecretKey(
                SecurityConfig.DEV_DEFAULT_JWT_SECRET, new String[]{"test"})).isNotNull();
    }

    @Test
    void emptyProfilesWithDevDefaultReturnsKey() {
        assertThat(SecurityConfig.buildJwtSecretKey(
                SecurityConfig.DEV_DEFAULT_JWT_SECRET, new String[0])).isNotNull();
    }

    @Test
    void prodProfileWithDevDefaultFailsFast() {
        assertThatThrownBy(() -> SecurityConfig.buildJwtSecretKey(
                SecurityConfig.DEV_DEFAULT_JWT_SECRET, new String[]{"prod"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be overridden in non-local profiles");
    }

    @Test
    void stagingProfileWithDevDefaultFailsFast() {
        assertThatThrownBy(() -> SecurityConfig.buildJwtSecretKey(
                SecurityConfig.DEV_DEFAULT_JWT_SECRET, new String[]{" Staging "}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be overridden in non-local profiles");
    }

    @Test
    void prodProfileWithStrongSecretReturnsKey() {
        assertThat(SecurityConfig.buildJwtSecretKey(
                STRONG_SECRET, new String[]{"prod"})).isNotNull();
    }

    @Test
    void shortSecretFailsLengthCheckOnAnyProfile() {
        assertThatThrownBy(() -> SecurityConfig.buildJwtSecretKey(
                "too-short", new String[]{"prod"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
        assertThatThrownBy(() -> SecurityConfig.buildJwtSecretKey(
                "too-short", new String[]{"local"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }
}
