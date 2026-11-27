package com.relicworker.notification.infrastructure;

import org.springframework.amqp.core.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@org.springframework.context.annotation.Profile("notification")
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spring.modulith.events.externalization.enabled", havingValue = "true", matchIfMissing = true)
public class NoticeRabbitConfiguration {
    public static final String EXCHANGE = "relic.notice.v1";
    public static final String QUEUE = "relic.notice.order.v1";
    public static final String ROUTING = "order.notice";
    public static final String DLX = "relic.notice.dlx.v1";
    public static final String DLQ = "relic.notice.dead.v1";
    @Bean
    Declarables noticeTopology() {
        // Durable queue giữ thông báo khi backend/consumer tắt; DLQ giữ message lỗi sau retry.
        var exchange = new DirectExchange(EXCHANGE, true, false);
        var dlx = new DirectExchange(DLX, true, false);
        var queue = QueueBuilder.durable(QUEUE).deadLetterExchange(DLX).deadLetterRoutingKey(ROUTING).build();
        var dead = QueueBuilder.durable(DLQ).build();
        return new Declarables(exchange, dlx, queue, dead,
                BindingBuilder.bind(queue).to(exchange).with(ROUTING),
                BindingBuilder.bind(dead).to(dlx).with(ROUTING));
    }
}
