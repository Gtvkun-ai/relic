package com.relic.catalog.application;

/**
 * Tập trung tên cache của Catalog V8 ở một chỗ.
 *
 * <h2>Vì sao không viết string trực tiếp trong từng {@code @Cacheable}?</h2>
 * <p>Tên cache là một phần của cache contract. Nó được dùng đồng thời bởi:</p>
 * <ul>
 *     <li>{@link CatalogQueryService} để khai báo use-case nào được cache;</li>
 *     <li>RedisCacheManager để gắn đúng serializer + TTL cho từng loại value;</li>
 *     <li>integration test để clear/quan sát đúng namespace;</li>
 *     <li>operator khi dùng Redis CLI để debug.</li>
 * </ul>
 * <p>Nếu mỗi nơi tự gõ string, chỉ một typo nhỏ cũng có thể tạo cache mới với default config hoặc làm test
 * quan sát sai keyspace. Constant giúp compiler giữ các nơi này đồng bộ.</p>
 *
 * <h2>Vì sao có hậu tố {@code -v1}?</h2>
 * <p>Redis là state dùng chung và entry có thể sống qua nhiều request/process. Nếu tương lai shape DTO hoặc
 * serializer thay đổi không tương thích, ta có thể chuyển sang {@code catalog-product-v2}. Key V1 cũ được
 * để tự expire theo TTL thay vì viết migration cho dữ liệu cache có thể tái tạo từ PostgreSQL.</p>
 *
 * <h2>Hai lớp versioning của V8</h2>
 * <pre>
 * relic:v8:                  -> generation của toàn keyspace/release
 * catalog-product-v1         -> generation của value contract cụ thể
 * </pre>
 * <p>Đây không phải version public API. Nó chỉ là chiến lược tránh deserialize nhầm cache value cũ bằng code mới.</p>
 */
public final class CatalogCacheNames {

    /**
     * Cache cho trang search/filter/sort/pagination công khai.
     * Value contract: {@link CatalogModels.CatalogPage} (v2: thêm images + attributes).
     */
    public static final String SEARCH = "catalog-search-v2";

    /**
     * Cache cho chi tiết sản phẩm theo slug.
     * Value contract: {@link CatalogModels.ProductSummary} (v2: thêm images + attributes).
     */
    public static final String PRODUCT = "catalog-product-v2";

    /**
     * Cache cho toàn bộ collection đang public.
     * Value contract: {@code List<CatalogModels.CollectionSummary>}.
     */
    public static final String COLLECTIONS = "catalog-collections-v1";

    /** Utility class chỉ chứa constant nên không cho khởi tạo. */
    private CatalogCacheNames() {
    }
}
