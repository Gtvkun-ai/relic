package com.relic.catalog.infrastructure.cache;

import com.relic.catalog.application.CatalogQuery;
import org.springframework.cache.interceptor.KeyGenerator;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Tạo key ổn định cho search cache.
 *
 * <p>Không dùng thẳng {@code CatalogQuery.toString()} vì:</p>
 * <ul>
 *     <li>format {@code toString()} của record không phải wire/cache contract lâu dài;</li>
 *     <li>query text do user nhập có thể rất dài, làm Redis key phình to;</li>
 *     <li>{@code 10.0} và {@code 10.00} có cùng nghĩa filter nhưng string khác nhau;</li>
 *     <li>search text của JPQL là case-insensitive nên "Moon" và "moon" nên hit cùng key.</li>
 * </ul>
 *
 * <p>Ta canonicalize tất cả filter rồi SHA-256. Hash KHÔNG phải để bảo mật bí mật; mục tiêu là key
 * ngắn, deterministic và không nhét raw search string vào Redis keyspace.</p>
 */
public final class CatalogSearchCacheKeyGenerator implements KeyGenerator {

    @Override
    public Object generate(Object target, Method method, Object... params) {
        if (params.length != 1 || !(params[0] instanceof CatalogQuery query)) {
            throw new IllegalArgumentException(
                    "catalogSearchKeyGenerator expects exactly one CatalogQuery parameter"
            );
        }

        var canonical = String.join("|",
                "q=" + normalizeCaseInsensitive(query.query()),
                "collection=" + normalizeExact(query.collectionSlug()),
                "min=" + normalizeMoney(query.minPrice()),
                "max=" + normalizeMoney(query.maxPrice()),
                "page=" + query.page(),
                "size=" + query.size(),
                "sort=" + query.sort().name()
        );

        return sha256(canonical);
    }

    private static String normalizeCaseInsensitive(String value) {
        return value == null ? "~" : value.toLowerCase(Locale.ROOT);
    }

    private static String normalizeExact(String value) {
        return value == null ? "~" : value;
    }

    private static String normalizeMoney(BigDecimal value) {
        if (value == null) {
            return "~";
        }

        // stripTrailingZeros làm 690000.0 và 690000.00 sinh cùng cache key.
        return value.stripTrailingZeros().toPlainString();
    }

    private static String sha256(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            // SHA-256 là thuật toán bắt buộc của Java runtime; nhánh này chỉ bảo vệ compile contract.
            throw new IllegalStateException("SHA-256 is unavailable in this Java runtime", exception);
        }
    }
}
