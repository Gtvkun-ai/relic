package com.relic.ordering.application;

import java.util.UUID;

public class OrderingException extends RuntimeException {

    public enum Reason {
        DROP_CLOSED, DROP_ACCOUNT_LIMIT, DROP_EDITION_LIMIT,
        EMPTY_CART,
        PRODUCT_UNAVAILABLE,
        PRICE_CHANGED,
        MULTIPLE_CURRENCIES,
        STOCK_UNAVAILABLE,
        INSUFFICIENT_STOCK,
        ORDER_NOT_FOUND,
        INVALID_STATE,
        CONCURRENT_MODIFICATION
    }

    private final Reason reason;
    private final UUID productId;

    private OrderingException(Reason reason, UUID productId, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.productId = productId;
    }

    public static OrderingException drop(Reason reason, UUID productId, String message) {
        return new OrderingException(reason, productId, message, null);
    }

    public static OrderingException emptyCart() {
        return new OrderingException(Reason.EMPTY_CART, null, "Cart is empty", null);
    }

    public static OrderingException productUnavailable(UUID productId) {
        return new OrderingException(
                Reason.PRODUCT_UNAVAILABLE,
                productId,
                "Product is no longer available for checkout: " + productId,
                null
        );
    }

    public static OrderingException priceChanged(UUID productId) {
        return new OrderingException(
                Reason.PRICE_CHANGED,
                productId,
                "Product price or currency changed; refresh cart before checkout: " + productId,
                null
        );
    }

    public static OrderingException multipleCurrencies() {
        return new OrderingException(
                Reason.MULTIPLE_CURRENCIES,
                null,
                "A single order cannot contain multiple currencies",
                null
        );
    }

    public static OrderingException stockUnavailable(UUID productId, Throwable cause) {
        return new OrderingException(
                Reason.STOCK_UNAVAILABLE,
                productId,
                "Inventory is not initialized or unavailable for product: " + productId,
                cause
        );
    }

    public static OrderingException insufficientStock(UUID productId, Throwable cause) {
        return new OrderingException(
                Reason.INSUFFICIENT_STOCK,
                productId,
                "Not enough stock for product: " + productId,
                cause
        );
    }

    public static OrderingException orderNotFound(UUID orderId) {
        return new OrderingException(Reason.ORDER_NOT_FOUND, null, "Order not found: " + orderId, null);
    }

    public static OrderingException invalidState(UUID orderId, String message) {
        return new OrderingException(Reason.INVALID_STATE, null, "Order " + orderId + ": " + message, null);
    }

    public static OrderingException inventoryState(UUID productId, String message, Throwable cause) {
        return new OrderingException(
                Reason.INVALID_STATE,
                productId,
                "Inventory state is inconsistent for product " + productId + ": " + message,
                cause
        );
    }

    public static OrderingException concurrentModification(Throwable cause) {
        return new OrderingException(
                Reason.CONCURRENT_MODIFICATION,
                null,
                "Checkout/order state changed concurrently; reload and retry",
                cause
        );
    }

    public Reason getReason() {
        return reason;
    }

    public UUID getProductId() {
        return productId;
    }
}
