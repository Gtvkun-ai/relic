package com.relic.catalog.application;

import java.math.BigDecimal;

/**
 * Input chuẩn hóa của use-case search Catalog.
 *
 * <p>Record này quan trọng với V8 vì cùng một object vừa được dùng để tạo SQL query, vừa được dùng để tạo cache identity.
 * Do đó validation/normalization phải xảy ra trước khi {@code CatalogSearchCacheKeyGenerator} nhìn thấy dữ liệu.</p>
 *
 * <p>Nguyên tắc: hai input có cùng semantics tìm kiếm nên được đưa về cùng biểu diễn khi hợp lý; input không hợp lệ phải bị
 * chặn sớm để không tạo cache key cho request mà repository cũng không nên chạy.</p>
 */
public record CatalogQuery(
        String query,
        String collectionSlug,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        int page,
        int size,
        CatalogSort sort
) {
    /**
     * Compact constructor normalize text/default sort và validate pagination/price range.
     */
    public CatalogQuery {
        // Blank search/filter được hiểu là không có filter, không phải chuỗi rỗng có semantics riêng.
        query = normalize(query);
        collectionSlug = normalize(collectionSlug);

        // API không truyền sort thì dùng NEWEST. Key generator vì vậy luôn nhìn thấy một sort cụ thể, không phải null.
        sort = sort == null ? CatalogSort.NEWEST : sort;

        // Pagination validation giữ PageRequest an toàn và ngăn cache key vô nghĩa kiểu page=-1.
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1 || size > 48) {
            throw new IllegalArgumentException("size must be between 1 and 48");
        }

        // Giá âm không có nghĩa trong Catalog hiện tại. Chặn ở application input thay vì để query DB xử lý tùy ý.
        if (minPrice != null && minPrice.signum() < 0) {
            throw new IllegalArgumentException("minPrice must be >= 0");
        }
        if (maxPrice != null && maxPrice.signum() < 0) {
            throw new IllegalArgumentException("maxPrice must be >= 0");
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("minPrice must be <= maxPrice");
        }
    }

    /**
     * Trim text và biến blank thành null.
     *
     * <p>Không lowercase ở đây vì record còn đại diện request semantics tổng quát. Riêng search text được cache key generator
     * lowercase vì repository search case-insensitive. Tách hai bước giúp normalization theo đúng trách nhiệm.</p>
     */
    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
