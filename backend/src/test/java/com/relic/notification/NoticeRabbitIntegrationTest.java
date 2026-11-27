package com.relic.notification;

import com.relic.notification.application.NoticeEvent;
import com.relic.notification.application.NotificationIntentType;
import com.relic.notification.infrastructure.NoticeRabbitConfiguration;
import com.relic.ordering.events.OrderConfirmed;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/** Broker thật + PostgreSQL thật: chứng minh event đi qua RabbitMQ, retry, DLQ và idempotency. */
@SpringBootTest(properties = {"spring.modulith.events.externalization.enabled=true", "RELIC_NOTICE_PUBLISH_INTERVAL_MS=200", "spring.rabbitmq.listener.simple.retry.enabled=true"})
@ActiveProfiles("test")
@Import({PostgresTestcontainersConfiguration.class, NoticeRabbitIntegrationTest.Broker.class})
class NoticeRabbitIntegrationTest {
    @TestConfiguration(proxyBeanMethods=false)
    static class Broker {
        @Bean @ServiceConnection RabbitMQContainer rabbitContainer() {
            return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.1.8-management-alpine"));
        }
    }
    @Autowired RabbitTemplate rabbit;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager tx;

    @Test void committedEventTravelsThroughBrokerAndDuplicateDoesNotCreateAnotherNotice() throws Exception {
        var event = new OrderConfirmed(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Instant.now());
        new TransactionTemplate(tx).executeWithoutResult(s -> events.publishEvent(event));
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
        while (count(event.eventId()) != 1 && System.nanoTime() < deadline) Thread.sleep(100);
        assertThat(count(event.eventId())).isEqualTo(1);
        var wire = new NoticeEvent(event.eventId(),event.orderId(),event.ownerId(),NotificationIntentType.ORDER_CONFIRMED,event.occurredAt());
        // Gửi một marker theo sau bản trùng; khi marker đã được xử lý, bản trùng trước nó đã qua consumer.
        // Dùng Message raw UTF-8 giống NoticeRabbitPublisher (tránh Jackson MessageConverter bọc thêm dấu ngoặc kép).
        var marker = new NoticeEvent(UUID.randomUUID(),event.orderId(),event.ownerId(),NotificationIntentType.ORDER_CONFIRMED,Instant.now());
        rabbit.send(NoticeRabbitConfiguration.EXCHANGE,NoticeRabbitConfiguration.ROUTING,rawText(wire.encode()));
        rabbit.send(NoticeRabbitConfiguration.EXCHANGE,NoticeRabbitConfiguration.ROUTING,rawText(marker.encode()));
        deadline = System.nanoTime() + java.time.Duration.ofSeconds(20).toNanos();
        while (count(marker.eventId()) != 1 && System.nanoTime() < deadline) Thread.sleep(100);
        assertThat(count(marker.eventId())).isEqualTo(1);
        assertThat(count(event.eventId())).isEqualTo(1);
    }
    @Test void rolledBackOrderEventDoesNotLeaveOutboxOrNotice() {
        var event = new OrderConfirmed(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Instant.now());
        new TransactionTemplate(tx).executeWithoutResult(s -> { events.publishEvent(event); s.setRollbackOnly(); });
        assertThat(jdbc.queryForObject("select count(*) from notification_outbox where event_id=?",Long.class,event.eventId())).isZero();
        assertThat(count(event.eventId())).isZero();
    }
    @Test void malformedMessageGoesToDeadLetterQueue() {
        rabbit.send(NoticeRabbitConfiguration.EXCHANGE, NoticeRabbitConfiguration.ROUTING, rawText("invalid-notice-v12"));
        var message = rabbit.receive(NoticeRabbitConfiguration.DLQ, 20000);
        assertThat(message).isNotNull();
        assertThat(new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("invalid-notice-v12");
    }
    private static org.springframework.amqp.core.Message rawText(String payload) {
        return MessageBuilder.withBody(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .setContentType("text/plain")
                .build();
    }
    private long count(UUID id) {
        return jdbc.queryForObject("select count(*) from notification_intents where source_event_id=?",Long.class,id);
    }
}
