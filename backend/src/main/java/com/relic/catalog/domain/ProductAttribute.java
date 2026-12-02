package com.relic.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "product_attributes")
public class ProductAttribute {

    @Id
    private UUID id;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "attr_key", nullable = false, length = 120)
    private String attrKey;

    @Column(name = "attr_value", nullable = false, length = 500)
    private String attrValue;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ProductAttribute() {
        // Dành cho JPA.
    }

    private ProductAttribute(UUID id, UUID productId, String attrKey, String attrValue, int sortOrder) {
        this.id = Objects.requireNonNull(id);
        this.productId = Objects.requireNonNull(productId);
        this.attrKey = requireText(attrKey, "attrKey", 120);
        this.attrValue = requireText(attrValue, "attrValue", 500);
        if (sortOrder < 0) {
            throw new IllegalArgumentException("sortOrder must be >= 0");
        }
        this.sortOrder = sortOrder;
    }

    public static ProductAttribute create(UUID productId, String attrKey, String attrValue, int sortOrder) {
        return new ProductAttribute(UUID.randomUUID(), productId, attrKey, attrValue, sortOrder);
    }

    public void update(String attrKey, String attrValue, int sortOrder) {
        this.attrKey = requireText(attrKey, "attrKey", 120);
        this.attrValue = requireText(attrValue, "attrValue", 500);
        if (sortOrder < 0) {
            throw new IllegalArgumentException("sortOrder must be >= 0");
        }
        this.sortOrder = sortOrder;
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        var trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " exceeds maximum length " + maxLength);
        }
        return trimmed;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getAttrKey() {
        return attrKey;
    }

    public String getAttrValue() {
        return attrValue;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
