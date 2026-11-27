package com.relicworker.notification.infrastructure;

import com.relicworker.notification.application.NoticeEvent;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;

@org.springframework.context.annotation.Profile("notification")
@Component
@ConditionalOnProperty(name = "spring.modulith.events.externalization.enabled", havingValue = "true", matchIfMissing = true)
public class NoticeRabbitConsumer {
    private final NotificationIntentStore intents;
    public NoticeRabbitConsumer(NotificationIntentStore intents) { this.intents = intents; }
    @RabbitListener(queues = NoticeRabbitConfiguration.QUEUE)
    @Transactional
    public void receive(Message message) {
        var event = NoticeEvent.decode(new String(message.getBody(), StandardCharsets.UTF_8));
        // DB commit trước khi listener trả về/ACK. Nếu broker giao lại, UNIQUE + ON CONFLICT chặn trùng.
        // Exception không bị nuốt; container retry hữu hạn rồi đưa sang DLQ.
        intents.record(event.eventId(),event.orderId(),event.ownerId(),event.type(),event.occurredAt());
    }
}
