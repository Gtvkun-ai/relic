package com.relic.cart.application;

import java.util.UUID;

public class CartException extends RuntimeException {

    public enum Reason {
        PRODUCT_UNAVAILABLE,
        ITEM_NOT_FOUND,
        CONCURRENT_MODIFICATION,
        INVALID_QUANTITY
    }

    private final Reason reason;

    private CartException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public static CartException productUnavailable(UUID productId) {
        return new CartException(
                Reason.PRODUCT_UNAVAILABLE,
                "Product " + productId + " is not available for sale",
                null
        );
    }

    public static CartException itemNotFound(UUID productId) {
        return new CartException(
                Reason.ITEM_NOT_FOUND,
                "Product " + productId + " is not in your cart",
                null
        );
    }

    public static CartException concurrentModification(Throwable cause) {
        return new CartException(
                Reason.CONCURRENT_MODIFICATION,
                "Cart was modified by another request; reload and retry",
                cause
        );
    }

    public static CartException invalidQuantity(String message) {
        return new CartException(Reason.INVALID_QUANTITY, message, null);
    }

    public Reason getReason() {
        return reason;
    }
}
