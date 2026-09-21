package com.relic.cart.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read model trả ra API; không expose JPA entity. */
public final class CartModels {

    private CartModels() {
    }

    public record CartView(
            UUID cartId,
            long version,
            List<ItemView> items,
            int totalQuantity,
            List<CurrencyTotal> totals,
            Instant updatedAt
    ) {
        public CartView {
            items = List.copyOf(items);
            totals = List.copyOf(totals);
        }

        public static CartView empty() {
            return new CartView(null, 0L, List.of(), 0, List.of(), null);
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

    public record CurrencyTotal(String currency, BigDecimal amount) {
    }
}
