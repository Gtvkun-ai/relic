package com.relic.catalog.application;

import java.math.BigDecimal;

public record CatalogQuery(
        String query,
        String collectionSlug,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        int page,
        int size,
        CatalogSort sort
) {
    public CatalogQuery {
        query = normalize(query);
        collectionSlug = normalize(collectionSlug);
        sort = sort == null ? CatalogSort.NEWEST : sort;

        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1 || size > 48) {
            throw new IllegalArgumentException("size must be between 1 and 48");
        }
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

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
