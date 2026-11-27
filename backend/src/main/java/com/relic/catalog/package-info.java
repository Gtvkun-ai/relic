/**
 * Catalog quản lý thông tin sản phẩm có thể trưng bày/bán.
 *
 * <h2>Ranh giới module</h2>
 * <p>Catalog sở hữu product metadata, collection, public search/read model và contract tối thiểu để module khác
 * kiểm tra product. Stock/reservation không nằm ở đây; chúng thuộc Inventory để Catalog không phình thành "god module".</p>
 *
 * <h2>V8 và Redis</h2>
 * <p>Redis KHÔNG trở thành một Spring Modulith business module mới. Nó chỉ là infrastructure backing store nằm bên trong
 * Catalog cho các read model UI của {@code CatalogQueryService}. Business graph liên-module vẫn đi qua public contract
 * {@code CatalogProducts} và contract đó không dùng Redis.</p>
 *
 * <pre>
 * HTTP/UI -> CatalogQueryService -> Redis (HIT) / PostgreSQL (MISS)
 * Cart/Ordering -> CatalogProducts -> PostgreSQL trực tiếp
 * </pre>
 *
 * <p>Nhờ vậy cache là technical edge, không phải business dependency.</p>
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Catalog",
        allowedDependencies = {"reporting", "identity"}
)
package com.relic.catalog;
