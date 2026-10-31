package com.relic.ordering;

import java.util.UUID;

/** Public error type for the Ordering -> Payment integration boundary. */
public class OrderPaymentException extends RuntimeException {
    public enum Reason { ORDER_NOT_FOUND, INVALID_STATE }
    private final Reason reason;
    public OrderPaymentException(Reason reason, UUID orderId, String message) {
        super("Order " + orderId + ": " + message);
        this.reason = reason;
    }
    public Reason reason() { return reason; }
}
