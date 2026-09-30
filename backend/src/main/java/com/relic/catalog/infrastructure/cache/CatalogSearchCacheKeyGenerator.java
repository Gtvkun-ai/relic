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
 * Sinh cache key deterministic cho use-case search Catalog.
 *
 * <h2>Vấn đề nếu dùng thẳng {@code CatalogQuery.toString()}</h2>
 * <p>Một search result chỉ được reuse an toàn khi MỌI input ảnh hưởng kết quả giống nhau về semantics.
 * Dùng {@code toString()} có một số vấn đề:</p>
 * <ul>
 *     <li>record {@code toString()} là representation phục vụ debug, không phải cache contract;</li>
 *     <li>raw search text có thể dài và làm keyspace khó đọc/tốn bộ nhớ;</li>
 *     <li>{@code 690000.0} và {@code 690000.00} là cùng giá trị nhưng chuỗi khác nhau;</li>
 *     <li>DB search text là case-insensitive nên {@code MOON} và {@code moon} nên reuse cùng entry;</li>
 *     <li>page/size/sort vẫn phải khác key, nếu không page 0 có thể trả nhầm cho page 1.</li>
 * </ul>
 *
 * <h2>Chiến lược V8</h2>
 * <ol>
 *     <li>Chuẩn hóa từng field theo đúng semantics của query.</li>
 *     <li>Ghép thành canonical string có thứ tự cố định.</li>
 *     <li>SHA-256 canonical string thành 64 ký tự hex.</li>
 * </ol>
 *
 * <p>Ví dụ canonical string nội bộ:</p>
 * <pre>
 * q=moon|collection=print-editions|min=600000|max=800000|page=0|size=12|sort=PRICE_ASC
 * </pre>
 * <p>Redis chỉ nhìn hash 64 ký tự. SHA-256 ở đây KHÔNG dùng để che bí mật; mục tiêu là key có kích thước cố định,
 * deterministic và không chứa raw user query.</p>
 *
 * <h2>Quy tắc rất quan trọng khi thêm filter mới</h2>
 * <p>Nếu sau này {@link CatalogQuery} có thêm field làm thay đổi SQL/result, field đó BẮT BUỘC phải được đưa vào
 * canonical string. Quên một field sẽ gây cache collision về semantics: hai request khác nhau có thể nhận cùng data.</p>
 */
public final class CatalogSearchCacheKeyGenerator implements KeyGenerator {

    /**
     * Spring Cache truyền target/method/params của method đang được intercept vào đây.
     * Generator này cố ý chỉ chấp nhận đúng signature {@code search(CatalogQuery)} để fail fast nếu bị dùng nhầm.
     */
    @Override
    public Object generate(Object target, Method method, Object... params) {
        if (params.length != 1 || !(params[0] instanceof CatalogQuery query)) {
            throw new IllegalArgumentException(
                    "catalogSearchKeyGenerator expects exactly one CatalogQuery parameter"
            );
        }

        // Thứ tự field trong canonical string là một phần của key algorithm.
        // Không đổi thứ tự tùy tiện giữa các version nếu muốn reuse key cũ.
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

    /**
     * Search text được DB xử lý case-insensitive, nên lowercase bằng {@link Locale#ROOT} để tránh behavior phụ thuộc locale máy.
     * Dùng ký hiệu {@code ~} cho null để phân biệt rõ "không có filter" với chuỗi rỗng sau canonicalization.
     */
    private static String normalizeCaseInsensitive(String value) {
        return value == null ? "~" : value.toLowerCase(Locale.ROOT);
    }

    /**
     * Collection slug hiện được xem là exact identifier. CatalogQuery đã trim input trước khi generator nhận nó.
     */
    private static String normalizeExact(String value) {
        return value == null ? "~" : value;
    }

    /**
     * Chuẩn hóa BigDecimal theo numeric value thay vì scale.
     *
     * <p>{@code 690000.0}, {@code 690000.00} và {@code 690000} đều phải tạo cùng key vì SQL filter có cùng semantics.
     * {@code stripTrailingZeros().toPlainString()} làm đúng việc đó mà không chuyển sang scientific notation.</p>
     */
    private static String normalizeMoney(BigDecimal value) {
        if (value == null) {
            return "~";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /**
     * Hash canonical string thành lowercase hexadecimal cố định 64 ký tự.
     */
    private static String sha256(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            // SHA-256 là thuật toán bắt buộc trong Java runtime chuẩn. Nếu nhánh này xảy ra thì runtime bị lỗi nghiêm trọng,
            // không nên âm thầm fallback sang hash yếu/khác vì sẽ thay đổi cache-key contract.
            throw new IllegalStateException("SHA-256 is unavailable in this Java runtime", exception);
        }
    }
}
