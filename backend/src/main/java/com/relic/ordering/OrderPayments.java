package com.relic.ordering;

import java.math.BigDecimal;
import java.util.UUID;

/** Public contract: only Payment orchestrates online order settlement. */
public interface OrderPayments {
    record PayableOrder(UUID orderId, UUID ownerId, BigDecimal subtotal, String currency) { }
    PayableOrder beginOnlinePayment(UUID orderId, UUID customerId);
    void settleOnlinePayment(UUID orderId, boolean succeeded);
}
