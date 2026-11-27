package com.relic.ordering.events;

import java.time.Instant;
import java.util.UUID;

/** Sự kiện một dòng hàng đã xác nhận. Không chứa email, giá hoặc thông tin thanh toán. */
public record ConfirmedProductUnits(UUID orderId, UUID productId, int quantity, Instant occurredAt) {}
