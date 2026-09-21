package com.relic.catalog.application;

import org.springframework.data.domain.Sort;

public enum CatalogSort {
    NEWEST(Sort.by(Sort.Direction.DESC, "createdAt")),
    PRICE_ASC(Sort.by(Sort.Direction.ASC, "price")),
    PRICE_DESC(Sort.by(Sort.Direction.DESC, "price")),
    NAME_ASC(Sort.by(Sort.Direction.ASC, "name"));

    private final Sort springSort;

    CatalogSort(Sort springSort) {
        this.springSort = springSort;
    }

    Sort springSort() {
        return springSort;
    }
}
