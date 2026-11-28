package com.relic.config;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class WebConfigOriginsTest {
    @Test void trimsAndNormalizesExactOrigins() {
        assertThat(WebConfig.normalizeOrigins(new String[]{" http://localhost:5173 , https://demo.example.com/", "https://DEMO.example.com:443"}))
                .containsExactly("http://localhost:5173","https://demo.example.com");
    }
    @Test void rejectsWildcardsAndPaths() {
        for (String input : new String[]{"*", "https://*.example.com", "https://example.com/api", "https://user@example.com", "https://example.com?x=1"})
            assertThatThrownBy(() -> WebConfig.normalizeOrigins(new String[]{input})).isInstanceOf(IllegalArgumentException.class);
    }
}
