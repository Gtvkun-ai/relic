package com.relic.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Redis thật cho V8 cache integration test.
 *
 * <p>Testcontainers core chưa bắt buộc phải có một Redis-specific module để dùng Redis. Spring Boot
 * 4.1 nhận GenericContainer bằng {@code @ServiceConnection(name = "redis")} và sinh connection
 * details cho Data Redis auto-configuration.</p>
 *
 * <p>Container test không bật password vì ServiceConnection sẽ override host/port/auth connection
 * details của application.yml. Production/local Docker Compose vẫn dùng password riêng.</p>
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestcontainersConfiguration {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse("redis:8.2-alpine"))
                .withExposedPorts(6379);
    }
}
