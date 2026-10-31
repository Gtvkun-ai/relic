/**
 * Notification materialize các side-effect thông báo từ business event của module khác.
 *
 * <p>V6 là lần đầu module này có logic thật. Notification KHÔNG được gọi trực tiếp từ OrderingService.
 * Nó chỉ biết public named interface {@code ordering::events}; do đó Ordering hoàn toàn không phụ thuộc ngược
 * về Notification.</p>
 *
 * <p>Điều này tạo dependency một chiều:</p>
 * <pre>
 * Ordering --publish--> OrderPlaced/Confirmed/Cancelled
 *                         ^
 *                         |
 *                  Notification listener
 * </pre>
 *
 * <p>Nếu ngày mai bỏ Notification hoặc thay bằng email provider/RabbitMQ consumer khác, transaction cốt lõi
 * của Ordering không cần sửa.</p>
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Notification",
        allowedDependencies = {"ordering::events", "identity"}
)
package com.relic.notification;
