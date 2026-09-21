package com.relic.cart.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Snapshot sản phẩm tại thời điểm Cart nhận thao tác add/update.
 *
 * <p>Đây là dữ liệu hiển thị và tính subtotal tạm thời, không phải giá bất biến của Order.
 * Checkout phải hỏi Catalog lại trước khi tạo Order snapshot.</p>
 */
public record CartProductSnapshot(
        UUID productId,
        String slug,
        String name,
        BigDecimal unitPrice,
        String currency
) {
    public CartProductSnapshot {
        Objects.requireNonNull(productId, "productId");
        slug = requireText(slug, "slug");
        name = requireText(name, "name");
        Objects.requireNonNull(unitPrice, "unitPrice");
        if (unitPrice.signum() < 0) {
            throw new IllegalArgumentException("unitPrice must be zero or positive");
        }
        currency = requireText(currency, "currency").toUpperCase();
        if (currency.length() != 3) {
            throw new IllegalArgumentException("currency must be a 3-letter code");
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
