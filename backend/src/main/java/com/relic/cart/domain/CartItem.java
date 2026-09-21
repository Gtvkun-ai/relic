package com.relic.cart.domain;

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
        name = "cart_items",
        uniqueConstraints = @UniqueConstraint(name = "uq_cart_items_cart_product", columnNames = {"cart_id", "product_id"})
)
public class CartItem {

    public static final int MAX_QUANTITY_PER_PRODUCT = 99;

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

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

    protected CartItem() {
        // Dành cho JPA.
    }

    private CartItem(Cart cart, CartProductSnapshot product, int quantity) {
        this.id = UUID.randomUUID();
        this.cart = Objects.requireNonNull(cart);
        this.productId = product.productId();
        refreshSnapshot(product);
        setQuantity(quantity);
    }

    static CartItem create(Cart cart, CartProductSnapshot product, int quantity) {
        return new CartItem(cart, product, quantity);
    }

    void addQuantity(int delta, CartProductSnapshot latestProduct) {
        requirePositive(delta);
        refreshSnapshot(latestProduct);
        setQuantity(Math.addExact(quantity, delta));
    }

    void setQuantityAndRefresh(int quantity, CartProductSnapshot latestProduct) {
        refreshSnapshot(latestProduct);
        setQuantity(quantity);
    }

    private void refreshSnapshot(CartProductSnapshot product) {
        if (!product.productId().equals(productId)) {
            throw new IllegalArgumentException("Cannot replace cart item with another product");
        }
        this.productSlug = product.slug();
        this.productName = product.name();
        this.unitPrice = product.unitPrice();
        this.currency = product.currency();
    }

    private void setQuantity(int value) {
        requirePositive(value);
        if (value > MAX_QUANTITY_PER_PRODUCT) {
            throw new IllegalArgumentException("quantity must be <= " + MAX_QUANTITY_PER_PRODUCT);
        }
        this.quantity = value;
    }

    private static void requirePositive(int value) {
        if (value <= 0) {
            throw new IllegalArgumentException("quantity must be greater than zero");
        }
    }

    public UUID getId() {
        return id;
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
