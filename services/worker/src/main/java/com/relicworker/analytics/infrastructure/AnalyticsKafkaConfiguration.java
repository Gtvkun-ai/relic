package com.relicworker.analytics.infrastructure;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@org.springframework.context.annotation.Profile("analytics")
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name="relic.analytics.enabled", havingValue="true")
public class AnalyticsKafkaConfiguration {
    public static final String TOPIC = "relic.analytics.v1";
    public static final String GROUP = "relic-analytics-v1";

    @Bean NewTopic analyticsTopic() {
        // Local single broker: RF=1; production cần RF>=3 và cấu hình bảo mật riêng.
        return TopicBuilder.name(TOPIC).partitions(3).replicas(1)
                .config("retention.ms", "604800000").build();
    }
    @Bean DefaultErrorHandler analyticsErrorHandler() {
        // Lỗi DB tạm thời: không được commit offset rồi mất event. Retry có backoff.
        // Message sai format được consumer quarantine riêng trước khi ACK.
        var handler = new DefaultErrorHandler(new FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.addRetryableExceptions(org.springframework.dao.DataAccessException.class);
        return handler;
    }
}
