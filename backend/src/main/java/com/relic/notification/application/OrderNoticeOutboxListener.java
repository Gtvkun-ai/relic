package com.relic.notification.application;

import com.relic.notification.infrastructure.NotificationOutbox;
import com.relic.ordering.events.OrderPlaced;
import com.relic.ordering.events.OrderConfirmed;
import com.relic.ordering.events.OrderCancelled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * V12: ghi outbox ngay trong transaction của Ordering, KHÔNG gọi RabbitMQ ở đây.
 * Nếu order rollback, outbox rollback; nếu broker tắt, order vẫn commit và worker gửi lại sau.
 * Listener Modulith V6 cũng ghi cùng eventId sau commit để phục hồi publication cũ;
 * unique key + giữ published_at đảm bảo hai đường ghi không sinh thêm message outbox.
 */
@Component
@ConditionalOnProperty(name = "spring.modulith.events.externalization.enabled", havingValue = "true", matchIfMissing = true)
@Transactional(propagation = Propagation.MANDATORY)
public class OrderNoticeOutboxListener {
    private final NotificationOutbox outbox;
    public OrderNoticeOutboxListener(NotificationOutbox outbox) { this.outbox = outbox; }
    @EventListener public void on(OrderPlaced e) {
        outbox.enqueue(new NoticeEvent(e.eventId(), e.orderId(), e.ownerId(), NotificationIntentType.ORDER_PLACED, e.occurredAt()));
    }
    @EventListener public void on(OrderConfirmed e) {
        outbox.enqueue(new NoticeEvent(e.eventId(), e.orderId(), e.ownerId(), NotificationIntentType.ORDER_CONFIRMED, e.occurredAt()));
    }
    @EventListener public void on(OrderCancelled e) {
        outbox.enqueue(new NoticeEvent(e.eventId(), e.orderId(), e.ownerId(), NotificationIntentType.ORDER_CANCELLED, e.occurredAt()));
    }
}
