package com.relic.catalog.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Các read model bất biến mà Catalog trả cho API/UI.
 *
 * <p>V8 cố ý cache các record này thay vì cache JPA entity. Read model có ba ưu điểm:</p>
 * <ol>
 *     <li>không mang lazy proxy/persistence context vào Redis;</li>
 *     <li>shape nhỏ, ổn định và đúng thứ UI cần;</li>
 *     <li>Jackson có thể serialize/deserialize trực tiếp thành JSON rõ ràng.</li>
 * </ol>
 *
 * <p>Nếu thay đổi không tương thích shape của một record đã cache, phải cân nhắc bump cache name từ
 * {@code -v1} sang {@code -v2} thay vì giả định Redis cũ tự hiểu contract mới.</p>
 */
public final class CatalogModels {

    private CatalogModels() {
    }

    /** Snapshot nhỏ của collection được nhúng trong product hoặc trả ở endpoint collections. */
    public record CollectionSummary(String slug, String name, String description) {
    }

    /**
     * Snapshot product dành cho storefront. Đây KHÔNG phải nguồn giá cuối cùng cho checkout.
     * Ordering vẫn phải revalidate qua {@code CatalogProducts} -> PostgreSQL.
     */
    public record ProductSummary(
            UUID id,
            String slug,
            String name,
            String description,
            BigDecimal price,
            String currency,
            String status,
            CollectionSummary collection,
            boolean limitedEdition,
            Integer editionSize
    ) {
    }

    /**
     * Một trang kết quả đã materialize đầy đủ. Toàn bộ metadata pagination là một phần của cache value,
     * còn page/size/sort/filter là một phần của cache key.
     */
    public record CatalogPage(
            List<ProductSummary> items,
            int page,
            int size,
            long totalItems,
            int totalPages,
            boolean first,
            boolean last
    ) {
    }
}
