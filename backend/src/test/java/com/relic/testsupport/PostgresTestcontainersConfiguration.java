package com.relic.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * PostgreSQL thật cho integration test.
 *
 * <p>Giữ cùng major version với infra/docker-compose.yml để test không vô tình chạy
 * trên H2 hoặc một PostgreSQL khác production/dev. Spring Boot quản lý lifecycle container.</p>
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withDatabaseName("relic_test")
                .withUsername("relic_test")
                .withPassword("relic_test_password");
    }
}
