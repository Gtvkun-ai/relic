package com.relic.catalog.infrastructure.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Policy cache riêng của Catalog.
 *
 * <p>Không hard-code TTL vào annotation vì TTL là quyết định vận hành, không phải business rule.
 * Dev/staging/production có thể override bằng env/properties mà không sửa Java code.</p>
 */
@ConfigurationProperties(prefix = "relic.catalog.cache")
public record CatalogCacheProperties(
        Duration searchTtl,
        Duration productTtl,
        Duration collectionsTtl,
        String keyPrefix
) {

    private static final Duration DEFAULT_SEARCH_TTL = Duration.ofSeconds(45);
    private static final Duration DEFAULT_PRODUCT_TTL = Duration.ofMinutes(2);
    private static final Duration DEFAULT_COLLECTIONS_TTL = Duration.ofMinutes(10);
    private static final String DEFAULT_KEY_PREFIX = "relic:v8:";

    public CatalogCacheProperties {
        searchTtl = positiveOrDefault(searchTtl, DEFAULT_SEARCH_TTL, "searchTtl");
        productTtl = positiveOrDefault(productTtl, DEFAULT_PRODUCT_TTL, "productTtl");
        collectionsTtl = positiveOrDefault(collectionsTtl, DEFAULT_COLLECTIONS_TTL, "collectionsTtl");
        keyPrefix = normalizePrefix(keyPrefix);
    }

    private static Duration positiveOrDefault(Duration value, Duration fallback, String field) {
        if (value == null) {
            return fallback;
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(field + " must be > 0");
        }
        return value;
    }

    private static String normalizePrefix(String value) {
        var prefix = value == null || value.isBlank() ? DEFAULT_KEY_PREFIX : value.trim();

        // Prefix kết thúc bằng ':' để Redis CLI đọc key dễ hơn:
        // relic:v8:catalog-product-v1::obsidian-relay-model
        return prefix.endsWith(":") ? prefix : prefix + ":";
    }
}
