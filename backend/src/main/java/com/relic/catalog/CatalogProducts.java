package com.relic.catalog;

import java.util.Optional;
import java.util.UUID;

/**
 * Public contract nhỏ của Catalog dành cho các module khác.
 *
 * <p>Inventory chỉ cần biết một product đang active và giới hạn edition của nó.
 * Không expose JPA entity/ProductRepository để tránh module khác phụ thuộc vào nội bộ Catalog.</p>
 */
public interface CatalogProducts {

    Optional<ProductReference> findActiveProduct(UUID productId);

    record ProductReference(
            UUID id,
            boolean limitedEdition,
            Integer editionSize
    ) {
    }
}
