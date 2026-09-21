package com.relic.ordering.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Business fact: merchant/admin đã confirm order và Inventory commit reservation thành công
 * trong transaction cốt lõi của Ordering.
 */
public record OrderConfirmed(
        UUID eventId,
        UUID orderId,
        UUID ownerId,
        Instant occurredAt
) {
    public OrderConfirmed {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }
}
