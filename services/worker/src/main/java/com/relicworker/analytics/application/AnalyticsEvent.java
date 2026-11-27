package com.relicworker.analytics.application;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;

/** Wire contract v1, delimiter cố định; không serialize entity/JWT hoặc dữ liệu người mua. */
public record AnalyticsEvent(UUID eventId, UUID productId, Kind kind, int quantity, Instant occurredAt) {
    public enum Kind { PRODUCT_VIEWED, PRODUCT_CONFIRMED }
    public AnalyticsEvent {
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(productId);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(occurredAt);
        if (quantity < 1 || quantity > 99 || (kind == Kind.PRODUCT_VIEWED && quantity != 1)) {
            throw new IllegalArgumentException("Số lượng event không hợp lệ");
        }
    }
    private static UUID key(String input) {
        return UUID.nameUUIDFromBytes(input.getBytes(StandardCharsets.UTF_8));
    }
    public static AnalyticsEvent view(UUID userId, UUID productId, Instant now) {
        // Một tài khoản / sản phẩm / ngày Việt Nam. Event chỉ chứa ID dẫn xuất, không chứa userId.
        LocalDate date = now.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
        return new AnalyticsEvent(key("view:v1:" + userId + ":" + productId + ":" + date),
                productId, Kind.PRODUCT_VIEWED, 1, now);
    }
    public static AnalyticsEvent confirmed(UUID orderId, UUID productId, int quantity, Instant now) {
        // order + product duy nhất trong order_items; retry không được tạo event mới.
        return new AnalyticsEvent(key("confirmed:v1:" + orderId + ":" + productId),
                productId, Kind.PRODUCT_CONFIRMED, quantity, now);
    }
    public String encode() {
        return "v1|" + eventId + "|" + productId + "|" + kind + "|" + quantity + "|" + occurredAt;
    }
    public static AnalyticsEvent decode(String raw) {
        if (raw == null || raw.length() > 512) throw new IllegalArgumentException("Invalid event size");
        var parts = raw.split("\\|", -1);
        if (parts.length != 6 || !parts[0].equals("v1")) throw new IllegalArgumentException("Invalid event version");
        try {
            return new AnalyticsEvent(UUID.fromString(parts[1]), UUID.fromString(parts[2]),
                    Kind.valueOf(parts[3]), Integer.parseInt(parts[4]), Instant.parse(parts[5]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid analytics payload", e);
        }
    }
}
