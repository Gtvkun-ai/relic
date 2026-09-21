package com.relic.catalog.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class CatalogModels {

    private CatalogModels() {
    }

    public record CollectionSummary(String slug, String name, String description) {
    }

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
