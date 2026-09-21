package com.relic.catalog.application;

public class CatalogProductNotFoundException extends RuntimeException {

    public CatalogProductNotFoundException(String slug) {
        super("Không tìm thấy sản phẩm đang hoạt động với slug: " + slug);
    }
}
