package com.relicworker.analytics.infrastructure;

import com.relicworker.analytics.application.AnalyticsEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;

@org.springframework.context.annotation.Profile("analytics")
@Component
@ConditionalOnProperty(name="relic.analytics.enabled", havingValue="true")
public class AnalyticsKafkaConsumer {
    private final JdbcTemplate jdbc;
    public AnalyticsKafkaConsumer(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @KafkaListener(topics=AnalyticsKafkaConfiguration.TOPIC, groupId=AnalyticsKafkaConfiguration.GROUP)
    @Transactional
    public void consume(ConsumerRecord<String,String> record) {
        AnalyticsEvent event;
        try {
            event = AnalyticsEvent.decode(record.value());
            if (!event.productId().toString().equals(record.key())) throw new IllegalArgumentException("Invalid key");
            // Chặn timestamp vô lý làm lỗi JDBC hoặc làm sai cửa sổ thống kê.
            if (event.occurredAt().isBefore(java.time.Instant.parse("2000-01-01T00:00:00Z")) ||
                    event.occurredAt().isAfter(java.time.Instant.now().plusSeconds(300))) throw new IllegalArgumentException("Invalid timestamp");
        } catch (IllegalArgumentException invalid) {
            jdbc.update("insert into analytics_rejected_records(topic,partition_id,record_offset) values (?,?,?) on conflict do nothing",
                    record.topic(), record.partition(), record.offset());
            return;
        }
        // Transaction DB commit trước khi listener trả về; AckMode.RECORD commit offset sau đó.
        // Nếu process chết giữa DB commit và offset commit, Kafka giao lại nhưng không đếm thêm.
        jdbc.update("""
                insert into analytics_events(event_id,product_id,event_type,quantity,occurred_at)
                values (?,?,?,?,?) on conflict(event_id) do nothing
                """, event.eventId(),event.productId(),event.kind().name(),event.quantity(),Timestamp.from(event.occurredAt()));
    }
}
