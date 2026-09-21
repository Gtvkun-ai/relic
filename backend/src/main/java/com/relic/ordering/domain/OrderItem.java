package com.relic.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "order_items",
        uniqueConstraints = @UniqueConstraint(name = "uq_order_items_order_product", columnNames = {"order_id", "product_id"})
)
public class OrderItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "product_slug", nullable = false, length = 140)
    private String productSlug;

    @Column(name = "product_name", nullable = false, length = 220)
    private String productName;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private int quantity;

    protected OrderItem() {
        // Dành cho JPA.
    }

    static OrderItem from(Order order, OrderLineSnapshot snapshot) {
        var item = new OrderItem();
        item.id = UUID.randomUUID();
        item.order = Objects.requireNonNull(order);
        item.productId = Objects.requireNonNull(snapshot.productId());
        item.productSlug = requireText(snapshot.slug(), "slug");
        item.productName = requireText(snapshot.name(), "name");
        item.unitPrice = requirePrice(snapshot.unitPrice());
        item.currency = requireCurrency(snapshot.currency());
        if (snapshot.quantity() <= 0 || snapshot.quantity() > 99) {
            throw new IllegalArgumentException("order quantity must be between 1 and 99");
        }
        item.quantity = snapshot.quantity();
        return item;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }

    private static BigDecimal requirePrice(BigDecimal value) {
        if (value == null || value.signum() < 0) {
            throw new IllegalArgumentException("unitPrice must be zero or positive");
        }
        return value;
    }

    private static String requireCurrency(String value) {
        var currency = requireText(value, "currency").toUpperCase();
        if (currency.length() != 3) {
            throw new IllegalArgumentException("currency must contain exactly 3 letters");
        }
        return currency;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getProductSlug() {
        return productSlug;
    }

    public String getProductName() {
        return productName;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public String getCurrency() {
        return currency;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal lineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
