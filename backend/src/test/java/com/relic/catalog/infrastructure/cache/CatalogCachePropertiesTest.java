package com.relic.catalog.infrastructure.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cho operational policy của V8 cache.
 *
 * <p>Test này không cần Spring hay Redis. Mục tiêu là chứng minh phần normalize/validate config deterministic,
 * để lỗi cấu hình bị phát hiện sớm trước khi request thật chạy.</p>
 */
class CatalogCachePropertiesTest {

    @Test
    void missingValuesUseSafeV8Defaults() {
        var properties = new CatalogCacheProperties(null, null, null, null);

        assertThat(properties.searchTtl()).isEqualTo(Duration.ofSeconds(45));
        assertThat(properties.productTtl()).isEqualTo(Duration.ofMinutes(2));
        assertThat(properties.collectionsTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.keyPrefix()).isEqualTo("relic:v8:");
    }

    @Test
    void keyPrefixIsTrimmedAndAlwaysEndsWithColon() {
        var properties = new CatalogCacheProperties(
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                Duration.ofSeconds(20),
                "  relic:test  "
        );

        assertThat(properties.keyPrefix()).isEqualTo("relic:test:");
    }

    @Test
    void nonPositiveTtlFailsFastInsteadOfSilentlyDisablingCache() {
        assertThatThrownBy(() -> new CatalogCacheProperties(
                Duration.ZERO,
                Duration.ofSeconds(10),
                Duration.ofSeconds(20),
                "relic:v8:"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("searchTtl");
    }
}
