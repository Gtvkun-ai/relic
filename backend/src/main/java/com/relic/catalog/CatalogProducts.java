package com.relic.catalog;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Public contract nhỏ của Catalog dành cho các module khác.
 *
 * <p>Module khác không được lấy JPA entity/ProductRepository. Mỗi use-case chỉ nhận
 * đúng lượng dữ liệu nó cần qua read model bất biến.</p>
 */
public interface CatalogProducts {

    java.util.List<ProductReference> listActiveEditions();

    /** V15: batch lookup metadata cho Analytics; chỉ trả sản phẩm ACTIVE. */
    java.util.List<RankedProduct> findActiveSummaries(java.util.Collection<UUID> ids);

    record RankedProduct(UUID id, String slug, String name, String primaryImageUrl) {
        public RankedProduct(UUID id, String slug, String name) {
            this(id, slug, name, null);
        }
    }

    /** Danh sách URL ảnh sản phẩm (ưu tiên ảnh chính trước) cho các module cần hiển thị media. */
    java.util.List<String> findProductImageUrls(UUID productId);

    /** Contract tối thiểu cho Inventory: chỉ cần edition metadata. */
    Optional<ProductReference> findActiveProduct(UUID productId);

    /**
     * Contract dành cho Cart: ngoài identity của product còn cần snapshot tên/giá hiện tại.
     * Snapshot ở Cart không phải giá giao dịch cuối cùng; Ordering V5 phải revalidate trước checkout.
     */
    Optional<SellableProduct> findSellableProduct(UUID productId);

    record ProductReference(
            UUID id,
            boolean limitedEdition,
            Integer editionSize
    ) {
    }

    record SellableProduct(
            UUID id,
            String slug,
            String name,
            BigDecimal price,
            String currency,
            String primaryImageUrl
    ) {
        public SellableProduct(UUID id, String slug, String name, BigDecimal price, String currency) {
            this(id, slug, name, price, currency, null);
        }
    }
}
