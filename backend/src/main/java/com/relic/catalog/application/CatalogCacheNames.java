package com.relic.catalog.application;

/**
 * Tên cache thuộc read path của Catalog.
 *
 * <p>V8 cố ý version hóa tên cache bằng hậu tố {@code -v1}. Redis là state dùng chung giữa nhiều
 * instance/process; nếu shape DTO hoặc cách serialize thay đổi ở tương lai, ta có thể chuyển sang
 * {@code -v2} thay vì cố deserialize dữ liệu V1 bằng code V2. Đây là một cách cache migration rất
 * rẻ và an toàn cho dữ liệu vốn có thể tái tạo từ PostgreSQL.</p>
 *
 * <p>Class đặt ở application package vì {@link CatalogQueryService} là nơi tuyên bố use-case nào
 * được cache. Chi tiết Redis, TTL, serializer và key prefix vẫn nằm hoàn toàn ở infrastructure.</p>
 */
public final class CatalogCacheNames {

    /** Cache cho trang search/filter/sort/pagination công khai. */
    public static final String SEARCH = "catalog-search-v1";

    /** Cache cho trang chi tiết sản phẩm theo slug. */
    public static final String PRODUCT = "catalog-product-v1";

    /** Cache cho danh sách collection công khai. */
    public static final String COLLECTIONS = "catalog-collections-v1";

    private CatalogCacheNames() {
    }
}
