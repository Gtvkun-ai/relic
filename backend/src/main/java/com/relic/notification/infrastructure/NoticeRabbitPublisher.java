package com.relic.notification.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "spring.modulith.events.externalization.enabled", havingValue = "true", matchIfMissing = true)
public class NoticeRabbitPublisher {
    private static final Logger log = LoggerFactory.getLogger(NoticeRabbitPublisher.class);
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;
    public NoticeRabbitPublisher(JdbcTemplate jdbc, RabbitTemplate rabbit) { this.jdbc = jdbc; this.rabbit = rabbit; }

    @Scheduled(fixedDelayString = "${RELIC_NOTICE_PUBLISH_INTERVAL_MS:2000}")
    @Transactional
    public void publishDue() {
        // Không giữ lock trên orders/inventory. Nhiều worker dùng SKIP LOCKED để không tranh một outbox row.
        var rows = jdbc.query("""
                select event_id,payload,attempts from notification_outbox
                where published_at is null and next_attempt_at <= now() order by created_at limit 1 for update skip locked
                """, (rs,n) -> new Row(rs.getObject(1, UUID.class),rs.getString(2),rs.getInt(3)));
        for (var row : rows) {
            try {
                var props = new MessageProperties();
                props.setContentType("text/plain");
                props.setContentEncoding("UTF-8");
                props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                props.setMessageId(row.id().toString());
                var correlation = new CorrelationData(row.id().toString());
                rabbit.send(NoticeRabbitConfiguration.EXCHANGE, NoticeRabbitConfiguration.ROUTING,
                        new Message(row.payload().getBytes(StandardCharsets.UTF_8), props), correlation);
                // ACK của broker chưa đủ nếu routing không có queue; kiểm tra publisher return nữa.
                var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
                if (!confirm.isAck() || correlation.getReturned() != null) throw new IllegalStateException("Broker chưa nhận/route message");
                jdbc.update("update notification_outbox set published_at=now() where event_id=?", row.id());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return; // Giữ nguyên outbox cho lần chạy sau.
            } catch (Exception failure) {
                int delay = Math.min(300, 1 << Math.min(row.attempts() + 1, 8));
                jdbc.update("update notification_outbox set attempts=attempts+1,next_attempt_at=now()+(? * interval '1 second') where event_id=?", delay,row.id());
                log.warn("Notice publish chưa thành công eventId={}, sẽ thử lại",row.id());
            }
        }
    }
    private record Row(UUID id,String payload,int attempts) {}
}
