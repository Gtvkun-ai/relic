package com.relic.cart;

import java.util.UUID;

/** Exception public của Cart dành cho flow xuyên module như Ordering. */
public class CartOperationException extends RuntimeException {

    public enum Reason {
        ACTIVE_CART_NOT_FOUND,
        CART_ALREADY_CHECKED_OUT,
        CONCURRENT_MODIFICATION
    }

    private final Reason reason;
    private final UUID cartId;

    private CartOperationException(Reason reason, UUID cartId, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.cartId = cartId;
    }

    public static CartOperationException activeCartNotFound(UUID ownerId) {
        return new CartOperationException(
                Reason.ACTIVE_CART_NOT_FOUND,
                null,
                "No active cart exists for owner: " + ownerId,
                null
        );
    }

    public static CartOperationException alreadyCheckedOut(UUID cartId) {
        return new CartOperationException(
                Reason.CART_ALREADY_CHECKED_OUT,
                cartId,
                "Cart is no longer active: " + cartId,
                null
        );
    }

    public static CartOperationException concurrentModification(UUID cartId, Throwable cause) {
        return new CartOperationException(
                Reason.CONCURRENT_MODIFICATION,
                cartId,
                "Cart changed concurrently during checkout: " + cartId,
                cause
        );
    }

    public Reason getReason() {
        return reason;
    }

    public UUID getCartId() {
        return cartId;
    }
}
