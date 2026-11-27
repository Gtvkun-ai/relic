package com.relic.analytics.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name="relic.analytics.enabled", havingValue="true")
public class AnalyticsKafkaPublisher {
    private static final Logger log = LoggerFactory.getLogger(AnalyticsKafkaPublisher.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String,String> kafka;
    public AnalyticsKafkaPublisher(JdbcTemplate jdbc, KafkaTemplate<String,String> kafka) {
        this.jdbc = jdbc; this.kafka = kafka;
    }
    @Scheduled(fixedDelayString="${relic.analytics.publish-delay-ms:500}")
    @Transactional
    public void publishDue() {
        // Chỉ lock row outbox, không lock order/inventory. SKIP LOCKED hỗ trợ nhiều replica.
        var rows = jdbc.query("""
                select event_id, product_id, payload, attempts from analytics_outbox
                where published_at is null and next_attempt_at <= now()
                order by created_at, event_id limit 1 for update skip locked
                """, (rs,n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4)));
        for (var row : rows) {
            try {
                // Key productId giúp event của cùng sản phẩm vào cùng partition. Chỉ đánh dấu sau ACK.
                kafka.send(AnalyticsKafkaConfiguration.TOPIC, row.productId().toString(), row.payload()).get(8, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); return;
            } catch (Exception failure) {
                int delay = Math.min(300, 1 << Math.min(row.attempts()+1, 8));
                jdbc.update("update analytics_outbox set attempts=attempts+1,next_attempt_at=now()+(? * interval '1 second') where event_id=?", delay,row.eventId());
                log.warn("Kafka analytics chưa ACK event {}, sẽ retry", row.eventId());
                return;
            }
            // Nếu DB lỗi sau ACK, event sẽ được gửi lại. Consumer chống trùng bằng event_id.
            jdbc.update("update analytics_outbox set published_at=now() where event_id=?", row.eventId());
        }
    }
    private record Row(UUID eventId, UUID productId, String payload, int attempts) {}
}
