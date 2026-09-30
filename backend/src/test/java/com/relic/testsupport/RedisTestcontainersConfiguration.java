package com.relic.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Redis thật dành riêng cho các integration test của V8 Catalog cache.
 *
 * <h2>Vì sao dùng Testcontainers thay vì mock Redis?</h2>
 * <p>Unit test có thể chứng minh key generator/TTL property, nhưng không chứng minh được những chuyện chỉ xảy ra khi
 * Spring Cache + RedisCacheManager + serializer + Redis server phối hợp thật, ví dụ:</p>
 * <ul>
 *     <li>key prefix thực tế có đúng không;</li>
 *     <li>JSON serializer có deserialize lại record/generic List đúng type không;</li>
 *     <li>TTL có thật sự được ghi vào Redis không;</li>
 *     <li>cache HIT có thật sự bỏ qua PostgreSQL không.</li>
 * </ul>
 *
 * <h2>Vì sao dùng GenericContainer?</h2>
 * <p>Redis chỉ cần expose cổng 6379. Spring Boot nhận container này qua
 * {@code @ServiceConnection(name = "redis")} và sinh Redis connection details cho Data Redis auto-configuration.
 * Không cần hard-code random mapped port vào test property.</p>
 *
 * <h2>Vì sao test container không bật password?</h2>
 * <p>Mục tiêu test ở đây là cache semantics, không phải Redis authentication. ServiceConnection override host/port
 * của application config; local Docker Compose vẫn dùng password. Tách hai concern giúp integration test gọn và ổn định hơn.</p>
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestcontainersConfiguration {

    /**
     * Dùng cùng Redis major/minor với local Compose để giảm khả năng test trên server version khác môi trường dev.
     */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse("redis:8.2-alpine"))
                .withExposedPorts(6379);
    }
}
