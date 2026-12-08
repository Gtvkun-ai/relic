package com.relic.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 140)
    private String slug;

    @Column(nullable = false, length = 220)
    private String name;

    @Column(nullable = false, length = 1600)
    private String description;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private ProductStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "collection_id")
    private ProductCollection collection;

    @Column(name = "limited_edition", nullable = false)
    private boolean limitedEdition;

    @Column(name = "edition_size")
    private Integer editionSize;

    @Column(length = 4000)
    private String story;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Product() {
        // Dành cho JPA.
    }

    private Product(
            UUID id,
            String slug,
            String name,
            String description,
            BigDecimal price,
            String currency,
            ProductStatus status,
            ProductCollection collection,
            boolean limitedEdition,
            Integer editionSize,
            String story
    ) {
        this.id = Objects.requireNonNull(id);
        this.slug = requireText(slug, "slug");
        this.name = requireText(name, "name");
        this.description = requireText(description, "description");
        this.price = requirePositive(price);
        this.currency = requireCurrency(currency);
        this.status = Objects.requireNonNull(status);
        this.collection = collection;
        this.limitedEdition = limitedEdition;
        this.editionSize = validateEditionSize(limitedEdition, editionSize);
        this.story = normalizeStory(story);
    }

    public static Product active(
            String slug,
            String name,
            String description,
            BigDecimal price,
            String currency,
            ProductCollection collection,
            boolean limitedEdition,
            Integer editionSize
    ) {
        return active(slug, name, description, price, currency, collection, limitedEdition, editionSize, null);
    }

    public static Product active(
            String slug,
            String name,
            String description,
            BigDecimal price,
            String currency,
            ProductCollection collection,
            boolean limitedEdition,
            Integer editionSize,
            String story
    ) {
        return new Product(
                UUID.randomUUID(), slug, name, description, price, currency,
                ProductStatus.ACTIVE, collection, limitedEdition, editionSize, story
        );
    }

    /** Sửa metadata sản phẩm; edition size phải được kiểm soát cả ở Inventory nếu đã bán. */
    public void updateDetails(String name, String description, BigDecimal price) {
        this.name = requireText(name, "name");
        this.description = requireText(description, "description");
        this.price = requirePositive(price);
    }

    public void updateCollection(ProductCollection collection) {
        this.collection = collection;
    }

    public void updateEditionSize(Integer editionSize) {
        this.editionSize = validateEditionSize(this.limitedEdition, editionSize);
    }

    /** Câu chuyện/nguồn gốc do người bán tự viết; tùy chọn (null/blank -> null, có thì trim, tối đa 4000 ký tự). */
    public void updateStory(String story) {
        this.story = normalizeStory(story);
    }

    public void archive() { this.status = ProductStatus.ARCHIVED; }

    public void activate() { this.status = ProductStatus.ACTIVE; }

    @PrePersist
    void onCreate() {
        var now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    private static BigDecimal requirePositive(BigDecimal value) {
        if (value == null || value.signum() < 0) {
            throw new IllegalArgumentException("price must be zero or positive");
        }
        return value;
    }

    private static String requireCurrency(String value) {
        var currency = requireText(value, "currency").toUpperCase();
        if (currency.length() != 3) {
            throw new IllegalArgumentException("currency must use ISO-4217 style 3-letter code");
        }
        return currency;
    }

    private static Integer validateEditionSize(boolean limitedEdition, Integer editionSize) {
        if (!limitedEdition) {
            return null;
        }
        if (editionSize == null || editionSize <= 0) {
            throw new IllegalArgumentException("limited edition product requires editionSize > 0");
        }
        return editionSize;
    }

    private static String normalizeStory(String story) {
        if (story == null || story.isBlank()) {
            return null;
        }
        var trimmed = story.trim();
        if (trimmed.length() > 4000) {
            throw new IllegalArgumentException("story must not exceed 4000 characters");
        }
        return trimmed;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public String getCurrency() {
        return currency;
    }

    public ProductStatus getStatus() {
        return status;
    }

    public ProductCollection getCollection() {
        return collection;
    }

    public boolean isLimitedEdition() {
        return limitedEdition;
    }

    public Integer getEditionSize() {
        return editionSize;
    }

    public String getStory() {
        return story;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
