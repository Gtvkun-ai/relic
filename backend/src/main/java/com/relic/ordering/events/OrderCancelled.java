package com.relic.ordering.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Business fact: pending order đã được cancel và Inventory release reservation thành công
 * trong transaction cốt lõi của Ordering.
 */
public record OrderCancelled(
        UUID eventId,
        UUID orderId,
        UUID ownerId,
        Instant occurredAt
) {
    public OrderCancelled {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }
}
