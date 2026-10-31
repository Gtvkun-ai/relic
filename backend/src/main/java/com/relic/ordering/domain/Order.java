package com.relic.ordering.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Aggregate root sở hữu snapshot giao dịch và state transition của order. */
@Entity(name = "RelicOrder")
@Table(name = "orders")
public class Order {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "source_cart_id", nullable = false, unique = true)
    private UUID sourceCartId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OrderStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "online_payment_started", nullable = false)
    private boolean onlinePaymentStarted;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "reservation_expires_at", nullable = false)
    private Instant reservationExpiresAt;

    protected Order() {
        // Dành cho JPA.
    }

    public static Order place(UUID ownerId, UUID sourceCartId, List<OrderLineSnapshot> lines) {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(sourceCartId, "sourceCartId");
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Order requires at least one item");
        }

        var currency = lines.getFirst().currency().toUpperCase();
        if (lines.stream().anyMatch(line -> !currency.equalsIgnoreCase(line.currency()))) {
            throw new IllegalArgumentException("All order items must use the same currency");
        }

        var order = new Order();
        order.id = UUID.randomUUID();
        order.ownerId = ownerId;
        order.sourceCartId = sourceCartId;
        order.status = OrderStatus.PENDING_CONFIRMATION;
        order.reservationExpiresAt = Instant.now().plus(java.time.Duration.ofMinutes(15));
        order.currency = currency;
        lines.forEach(line -> order.items.add(OrderItem.from(order, line)));
        order.subtotal = order.items.stream()
                .map(OrderItem::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return order;
    }

    /** Online payment is single-attempt; while pending, no user/admin can settle it. */
    public void beginOnlinePayment() {
        requirePending();
        if (!Instant.now().isBefore(reservationExpiresAt)) {
            throw new IllegalStateException("Reservation expired; checkout again");
        }
        if (onlinePaymentStarted) {
            throw new IllegalStateException("Online payment already started for this order");
        }
        onlinePaymentStarted = true;
        touch();
    }

    public boolean isOnlinePaymentStarted() { return onlinePaymentStarted; }
    public Instant getReservationExpiresAt() { return reservationExpiresAt; }
    public boolean isUnpaidReservationExpired(Instant now) {
        return status == OrderStatus.PENDING_CONFIRMATION && !onlinePaymentStarted
                && !now.isBefore(reservationExpiresAt);
    }

    /**
     * Confirm chỉ hợp lệ khi stock vẫn đang ở trạng thái reserved.
     * Service sẽ gọi Inventory.commit trong cùng transaction ngay sau transition này.
     */
    public void confirm() {
        requirePending();
        status = OrderStatus.CONFIRMED;
        confirmedAt = Instant.now();
        touch();
    }

    /** Cancel pending order; Inventory.release sẽ chạy cùng transaction để trả reservation. */
    public void cancel() {
        requirePending();
        status = OrderStatus.CANCELLED;
        cancelledAt = Instant.now();
        touch();
    }

    private void requirePending() {
        if (status != OrderStatus.PENDING_CONFIRMATION) {
            throw new IllegalStateException("Only PENDING_CONFIRMATION order can transition, current=" + status);
        }
    }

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

    @PreUpdate
    void onUpdate() {
        if (updatedAt == null) {
            updatedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public UUID getSourceCartId() {
        return sourceCartId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public long getVersion() {
        return version;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}
