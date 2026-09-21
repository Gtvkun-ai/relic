package com.relic.ordering.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Business fact: một Order đã được tạo thành công và transaction gốc đang chuẩn bị commit.
 *
 * <p>Event mang snapshot tối thiểu đủ cho consumer thứ cấp. Notification không cần gọi ngược vào Ordering
 * chỉ để biết owner/total/currency, nhờ đó giảm coupling và tránh N+1 call giữa module.</p>
 *
 * @param eventId       id bất biến của chính event; consumer dùng làm idempotency key khi retry/resubmit
 * @param orderId       id của order đã được tạo
 * @param ownerId       user sở hữu order
 * @param sourceCartId  cart đã tạo ra order, hữu ích cho audit/correlation
 * @param subtotal      tổng tiền được snapshot tại thời điểm checkout
 * @param currency      ISO-style 3-letter currency code RELIC đang dùng
 * @param itemCount     tổng số đơn vị hàng trong order, không phải số dòng
 * @param occurredAt    thời điểm business fact xảy ra, không phải thời điểm listener xử lý
 */
public record OrderPlaced(
        UUID eventId,
        UUID orderId,
        UUID ownerId,
        UUID sourceCartId,
        BigDecimal subtotal,
        String currency,
        int itemCount,
        Instant occurredAt
) {
    public OrderPlaced {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(sourceCartId, "sourceCartId");
        Objects.requireNonNull(subtotal, "subtotal");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (itemCount < 1) {
            throw new IllegalArgumentException("itemCount must be positive");
        }
        currency = currency.toUpperCase();
    }
}
