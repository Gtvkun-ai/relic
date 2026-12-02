package com.relic.ordering.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read model REST của Ordering; entity JPA không được expose ra API. */
public final class OrderingModels {

    private OrderingModels() {
    }

    public record OrderView(
            UUID orderId,
            UUID sourceCartId,
            String status,
            String currency,
            BigDecimal subtotal,
            long version,
            List<ItemView> items,
            Instant createdAt,
            Instant updatedAt,
            Instant confirmedAt,
            Instant cancelledAt
    ) {
        public OrderView {
            items = List.copyOf(items);
        }
    }

    public record AdminOrderView(
            UUID orderId,
            UUID sourceCartId,
            UUID buyerId,
            String buyerEmail,
            String status,
            String currency,
            BigDecimal subtotal,
            long version,
            boolean onlinePaymentStarted,
            Instant reservationExpiresAt,
            List<ItemView> items,
            Instant createdAt,
            Instant updatedAt,
            Instant confirmedAt,
            Instant cancelledAt
    ) {
        public AdminOrderView {
            items = List.copyOf(items);
        }
    }

    public record AdminOrderPage(
            List<AdminOrderView> items,
            int page,
            int size,
            long totalItems,
            int totalPages
    ) {
        public AdminOrderPage {
            items = List.copyOf(items);
        }
    }

    public record ItemView(
            UUID productId,
            String slug,
            String name,
            BigDecimal unitPrice,
            String currency,
            int quantity,
            BigDecimal lineTotal
    ) {
    }
}
