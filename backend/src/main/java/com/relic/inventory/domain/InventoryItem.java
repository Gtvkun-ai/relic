package com.relic.inventory.domain;

import com.relic.inventory.InventoryOperationException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate tồn kho của một product.
 *
 * <p>onHand = số vật phẩm vật lý còn thuộc shop.
 * reserved = số đã giữ tạm cho checkout nhưng chưa commit thành sale.
 * available = onHand - reserved.</p>
 */
@Entity
@Table(name = "inventory_items")
public class InventoryItem {

    @Id
    private UUID id;

    @Column(name = "product_id", nullable = false, unique = true)
    private UUID productId;

    @Column(name = "on_hand", nullable = false)
    private int onHand;

    @Column(nullable = false)
    private int reserved;

    /**
     * Optimistic lock token. Hibernate thêm `and version = ?` vào UPDATE.
     * Nếu hai transaction cùng sửa một version cũ, transaction đến sau sẽ fail thay vì ghi đè stock.
     */
    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryItem() {
        // Dành cho JPA.
    }

    private InventoryItem(UUID id, UUID productId, int onHand) {
        this.id = Objects.requireNonNull(id);
        this.productId = Objects.requireNonNull(productId);
        if (onHand < 0) {
            throw new IllegalArgumentException("onHand must be zero or positive");
        }
        this.onHand = onHand;
        this.reserved = 0;
    }

    public static InventoryItem initialize(UUID productId, int onHand) {
        return new InventoryItem(UUID.randomUUID(), productId, onHand);
    }

    public void reserve(int quantity) {
        requirePositive(quantity);
        var available = available();
        if (quantity > available) {
            throw InventoryOperationException.insufficientStock(productId, quantity, available);
        }
        reserved += quantity;
    }

    public void release(int quantity) {
        requirePositive(quantity);
        if (quantity > reserved) {
            throw InventoryOperationException.invalidState(
                    productId,
                    "Cannot release " + quantity + " item(s); only " + reserved + " are reserved"
            );
        }
        reserved -= quantity;
    }

    public void commit(int quantity) {
        requirePositive(quantity);
        if (quantity > reserved) {
            throw InventoryOperationException.invalidState(
                    productId,
                    "Cannot commit " + quantity + " item(s); only " + reserved + " are reserved"
            );
        }

        // Commit một reservation thành sale thật: vật phẩm rời kho và reservation cũng biến mất.
        reserved -= quantity;
        onHand -= quantity;
    }

    /** Nhập thêm hàng vào kho; giữ nguyên reserved và invariant reserved <= onHand. */
    public void restock(int quantity) {
        requirePositive(quantity);
        try {
            onHand = Math.addExact(onHand, quantity);
        } catch (ArithmeticException overflow) {
            throw InventoryOperationException.invalidQuantity(productId, quantity);
        }
    }

    private void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw InventoryOperationException.invalidQuantity(productId, quantity);
        }
    }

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

    public int available() {
        return onHand - reserved;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getOnHand() {
        return onHand;
    }

    public int getReserved() {
        return reserved;
    }

    public long getVersion() {
        return version;
    }
}
