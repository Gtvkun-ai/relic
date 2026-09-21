package com.relic.cart.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate root của giỏ hàng.
 *
 * <p>Mọi mutation item phải đi qua Cart để parent được touch và @Version tăng.
 * Nhờ vậy hai request đồng thời trên cùng giỏ không âm thầm ghi đè nhau.</p>
 */
@Entity
@Table(name = "carts")
public class Cart {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private CartStatus status;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CartItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Cart() {
        // Dành cho JPA.
    }

    private Cart(UUID ownerId) {
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId);
        this.status = CartStatus.ACTIVE;
    }

    public static Cart activeFor(UUID ownerId) {
        return new Cart(ownerId);
    }

    public void add(CartProductSnapshot product, int quantity) {
        requireActive();
        var existing = findItem(product.productId());
        if (existing == null) {
            items.add(CartItem.create(this, product, quantity));
        } else {
            existing.addQuantity(quantity, product);
        }
        touch();
    }

    public void setQuantity(CartProductSnapshot product, int quantity) {
        requireActive();
        var item = requireItem(product.productId());
        item.setQuantityAndRefresh(quantity, product);
        touch();
    }

    public void remove(UUID productId) {
        requireActive();
        var item = requireItem(productId);
        items.remove(item);
        touch();
    }

    public void clear() {
        requireActive();
        if (!items.isEmpty()) {
            items.clear();
            touch();
        }
    }

    /**
     * Chốt cart sau khi Ordering đã tạo order và reserve stock thành công.
     * Cart rỗng không thể checkout vì không tạo ra giao dịch có ý nghĩa.
     */
    public void checkout() {
        requireActive();
        if (items.isEmpty()) {
            throw new IllegalStateException("Empty cart cannot be checked out");
        }
        status = CartStatus.CHECKED_OUT;
        touch();
    }

    private CartItem requireItem(UUID productId) {
        var item = findItem(productId);
        if (item == null) {
            throw new IllegalStateException("Product " + productId + " is not in this cart");
        }
        return item;
    }

    private CartItem findItem(UUID productId) {
        return items.stream()
                .filter(item -> item.getProductId().equals(productId))
                .findFirst()
                .orElse(null);
    }

    private void requireActive() {
        if (status != CartStatus.ACTIVE) {
            throw new IllegalStateException("Only ACTIVE cart can be modified");
        }
    }

    /** Explicit dirty marker để optimistic lock bảo vệ cả mutation nằm ở child entity. */
    private void touch() {
        updatedAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        var now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public CartStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
    }

    public List<CartItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
