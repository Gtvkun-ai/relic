package com.relicworker.notification.application;

import java.time.Instant;
import java.util.UUID;

/** Hợp đồng wire v1 đơn giản, không phụ thuộc Java serialization hoặc tên class bên gửi. */
public record NoticeEvent(UUID eventId, UUID orderId, UUID ownerId, NotificationIntentType type, Instant occurredAt) {
    public String encode() {
        return String.join("|", "v1", eventId.toString(), orderId.toString(), ownerId.toString(), type.name(), occurredAt.toString());
    }
    public static NoticeEvent decode(String payload) {
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 6 || !"v1".equals(fields[0])) throw new IllegalArgumentException("Notice schema không hợp lệ");
        return new NoticeEvent(UUID.fromString(fields[1]), UUID.fromString(fields[2]), UUID.fromString(fields[3]),
                NotificationIntentType.valueOf(fields[4]), Instant.parse(fields[5]));
    }
}
