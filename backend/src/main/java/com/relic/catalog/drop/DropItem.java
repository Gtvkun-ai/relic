package com.relic.catalog.drop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "drops")
public class DropItem {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 140)
    private String slug;

    @Column(nullable = false, length = 220)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "edition_size", nullable = false)
    private int editionSize;

    @Column(name = "per_account_limit", nullable = false)
    private int perAccountLimit;

    @Column(name = "opens_at", nullable = false)
    private Instant opensAt;

    @Column(name = "closes_at", nullable = false)
    private Instant closesAt;

    @Column(nullable = false, length = 40)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DropItem() {}

    public DropItem(UUID id, String slug, String name, String description, UUID productId,
                    int editionSize, int perAccountLimit, Instant opensAt, Instant closesAt,
                    String status, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.slug = slug;
        this.name = name;
        this.description = description;
        this.productId = productId;
        this.editionSize = editionSize;
        this.perAccountLimit = perAccountLimit;
        this.opensAt = opensAt;
        this.closesAt = closesAt;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static DropItem create(String slug, String name, String description, UUID productId,
                                  int editionSize, int perAccountLimit, Instant opensAt, Instant closesAt) {
        if (editionSize < 1 || perAccountLimit < 1 || perAccountLimit > editionSize || !opensAt.isBefore(closesAt))
            throw new IllegalArgumentException("Giới hạn mua hoặc thời gian mở bán không hợp lệ");
        var now = Instant.now();
        String initialStatus = now.isBefore(opensAt) ? "SCHEDULED" : (!now.isBefore(closesAt) ? "ENDED" : "LIVE");
        return new DropItem(UUID.randomUUID(), slug, name, description, productId, editionSize,
                perAccountLimit, opensAt, closesAt, initialStatus, now, now);
    }

    public UUID getId() { return id; }
    public String getSlug() { return slug; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public UUID getProductId() { return productId; }
    public int getEditionSize() { return editionSize; }
    public int getPerAccountLimit() { return perAccountLimit; }
    public Instant getOpensAt() { return opensAt; }
    public Instant getClosesAt() { return closesAt; }
    public boolean isCheckoutEnabled() { return "LIVE".equals(status) || "SCHEDULED".equals(status); }
    public String getStatus() {
        var now = Instant.now();
        if ("SCHEDULED".equals(status) && !now.isBefore(opensAt)) {
            return !now.isBefore(closesAt) ? "ENDED" : "LIVE";
        }
        if ("LIVE".equals(status) && !now.isBefore(closesAt)) {
            return "ENDED";
        }
        return status;
    }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

