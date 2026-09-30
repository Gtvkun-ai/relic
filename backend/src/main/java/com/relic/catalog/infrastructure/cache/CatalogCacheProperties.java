package com.relic.catalog.infrastructure.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Cấu hình vận hành của Redis cache dành riêng cho Catalog.
 *
 * <h2>Vì sao TTL nằm ở configuration chứ không hard-code trong {@code @Cacheable}?</h2>
 * <p>TTL không phải business rule kiểu "đơn hàng phải có ít nhất một item". TTL là operational policy:
 * production, staging và local có thể cần freshness/performance khác nhau. Vì vậy Java code chỉ khai báo
 * "use-case này cache được"; còn thời gian sống được bind từ {@code application.yml}/environment.</p>
 *
 * <h2>Defaults V8</h2>
 * <pre>
 * search       = 45 giây
 * product      = 2 phút
 * collections  = 10 phút
 * prefix       = relic:v8:
 * </pre>
 *
 * <p>Search có TTL ngắn nhất vì số combination filter/page/sort lớn và product price/status dễ thay đổi hơn
 * taxonomy collection. Collection đổi hiếm nên giữ lâu hơn để giảm query lặp.</p>
 *
 * <h2>Vì sao validate TTL > 0?</h2>
 * <p>TTL bằng 0 hoặc âm thường là lỗi cấu hình khó phát hiện. Nếu muốn tắt cache trong test, RELIC dùng
 * {@code spring.cache.type=none}; không dùng TTL âm/0 như một "công tắc" ngầm.</p>
 */
@ConfigurationProperties(prefix = "relic.catalog.cache")
public record CatalogCacheProperties(
        Duration searchTtl,
        Duration productTtl,
        Duration collectionsTtl,
        String keyPrefix
) {

    /** Default đủ ngắn để storefront không stale quá lâu nhưng vẫn hấp thụ repeated search traffic. */
    private static final Duration DEFAULT_SEARCH_TTL = Duration.ofSeconds(45);

    /** Product detail thường được mở lặp lại nhiều hơn một search combination nên có thể giữ lâu hơn search. */
    private static final Duration DEFAULT_PRODUCT_TTL = Duration.ofMinutes(2);

    /** Collection taxonomy đổi hiếm nhất trong ba read model nên TTL dài nhất. */
    private static final Duration DEFAULT_COLLECTIONS_TTL = Duration.ofMinutes(10);

    /**
     * Prefix toàn keyspace V8. Cache name sẽ được nối phía sau, ví dụ:
     * relic:v8:catalog-product-v1::my-product
     */
    private static final String DEFAULT_KEY_PREFIX = "relic:v8:";

    /**
     * Compact constructor chạy sau khi Spring bind property.
     *
     * <p>Nếu property bị bỏ trống -> dùng default. Nếu người vận hành truyền giá trị không hợp lệ -> fail fast
     * ngay lúc application start thay vì chạy với cache policy mơ hồ.</p>
     */
    public CatalogCacheProperties {
        searchTtl = positiveOrDefault(searchTtl, DEFAULT_SEARCH_TTL, "searchTtl");
        productTtl = positiveOrDefault(productTtl, DEFAULT_PRODUCT_TTL, "productTtl");
        collectionsTtl = positiveOrDefault(collectionsTtl, DEFAULT_COLLECTIONS_TTL, "collectionsTtl");
        keyPrefix = normalizePrefix(keyPrefix);
    }

    /**
     * Dùng fallback khi property không có; reject zero/negative khi property có nhưng sai.
     */
    private static Duration positiveOrDefault(Duration value, Duration fallback, String field) {
        if (value == null) {
            return fallback;
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(field + " must be > 0");
        }
        return value;
    }

    /**
     * Bảo đảm prefix luôn kết thúc bằng dấu {@code :} để key dễ đọc bằng Redis CLI.
     *
     * <p>Ví dụ người dùng cấu hình {@code relic:v8} hay {@code relic:v8:} đều cho cùng kết quả
     * {@code relic:v8:}. Điều này tránh key kiểu {@code relic:v8catalog-product-v1::...}.</p>
     */
    private static String normalizePrefix(String value) {
        var prefix = value == null || value.isBlank() ? DEFAULT_KEY_PREFIX : value.trim();
        return prefix.endsWith(":") ? prefix : prefix + ":";
    }
}
