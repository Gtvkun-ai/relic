package com.relicworker.notification.application;

/**
 * Loại notification intent nội bộ của module Notification.
 *
 * <p>Đây KHÔNG phải domain event. Domain event mô tả fact từ Ordering; intent mô tả việc Notification
 * quyết định sẽ xử lý fact đó như thế nào.</p>
 */
public enum NotificationIntentType {
    ORDER_PLACED,
    ORDER_CONFIRMED,
    ORDER_CANCELLED
}
