package com.relic.notification.application;

import com.relic.notification.infrastructure.NotificationIntentStore;
import com.relic.notification.infrastructure.NotificationOutbox;
import org.springframework.beans.factory.annotation.Value;
import com.relic.ordering.events.OrderCancelled;
import com.relic.ordering.events.OrderConfirmed;
import com.relic.ordering.events.OrderPlaced;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Integration listener của Notification dành cho event công khai từ Ordering.
 *
 * <h2>Lifecycle thực tế của một event</h2>
 * <pre>
 * 1. Ordering transaction đang mở
 * 2. Ordering publish OrderPlaced
 * 3. Spring Modulith ghi event_publication trong CÙNG transaction
 * 4. Ordering transaction COMMIT
 * 5. @ApplicationModuleListener chạy ASYNC, trong transaction REQUIRES_NEW
 * 6. Notification ghi notification_intents
 * 7. Listener return thành công
 * 8. Spring Modulith đánh publication thành COMPLETED
 * </pre>
 *
 * <p>Nếu bước 6/7 throw exception, publication không bị coi là hoàn tất. Registry giữ trạng thái để hệ thống
 * có thể resubmit sau này. Nhờ {@link NotificationIntentStore} idempotent, việc retry không tạo intent trùng.</p>
 *
 * <h2>Vì sao listener id viết cố định?</h2>
 * <p>Event Publication Registry lưu listener identifier cùng publication. Nếu để mặc định theo chữ ký method rồi
 * refactor tên class/method, identity của consumer cũng thay đổi. V6 đặt id có version rõ ràng để refactor code
 * không vô tình đổi integration contract. Chỉ tăng v2 khi semantics của consumer thực sự thay đổi.</p>
 */
@Component
public class OrderNotificationListener {

    private final NotificationIntentStore intents;

    private final NotificationOutbox outbox;
    private final boolean brokerEnabled;

    public OrderNotificationListener(NotificationIntentStore intents, NotificationOutbox outbox,
            @Value("${spring.modulith.events.externalization.enabled:true}") boolean brokerEnabled,
            @Value("${relic.services.split:false}") boolean split) {
        if (split && !brokerEnabled) throw new IllegalStateException("Microservices cần RabbitMQ externalization");
        this.intents = intents;
        this.outbox = outbox;
        this.brokerEnabled = brokerEnabled;
    }

    private void deliver(java.util.UUID eventId, java.util.UUID orderId, java.util.UUID ownerId,
            NotificationIntentType type, java.time.Instant occurredAt) {
        // V12: Listener sau commit ghi idempotent vào outbox (đã được ghi cùng transaction gốc), phục hồi publication cũ.
        // Profile test/local không broker vẫn ghi intent trực tiếp để giữ tương thích V6.
        if (brokerEnabled) outbox.enqueue(new NoticeEvent(eventId, orderId, ownerId, type, occurredAt));
        else intents.record(eventId, orderId, ownerId, type, occurredAt);
    }

    @ApplicationModuleListener(id = "notification.order-placed.v1")
    public void on(OrderPlaced event) {
        deliver(
                event.eventId(),
                event.orderId(),
                event.ownerId(),
                NotificationIntentType.ORDER_PLACED,
                event.occurredAt()
        );
    }

    @ApplicationModuleListener(id = "notification.order-confirmed.v1")
    public void on(OrderConfirmed event) {
        deliver(
                event.eventId(),
                event.orderId(),
                event.ownerId(),
                NotificationIntentType.ORDER_CONFIRMED,
                event.occurredAt()
        );
    }

    @ApplicationModuleListener(id = "notification.order-cancelled.v1")
    public void on(OrderCancelled event) {
        deliver(
                event.eventId(),
                event.orderId(),
                event.ownerId(),
                NotificationIntentType.ORDER_CANCELLED,
                event.occurredAt()
        );
    }
}
