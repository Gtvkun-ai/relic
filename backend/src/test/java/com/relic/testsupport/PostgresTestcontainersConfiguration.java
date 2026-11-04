package com.relic.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * PostgreSQL that for integration test.
 *
 * <p>Keep same major version as infra/docker-compose.yml so tests do not accidentally run
 * on H2 or a different PostgreSQL than production/dev. Spring Boot manages container lifecycle.</p>
 *
 * <p>PGTZ + TZ forced to UTC: the host JVM default (e.g. Asia/Saigon) is not recognised
 * by postgres:16 images tagged locally as postgres:17-alpine. UTC is always safe.</p>
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withDatabaseName("relic_test")
                .withUsername("relic_test")
                .withPassword("relic_test_password")
                .withEnv("PGTZ", "UTC")
                .withEnv("TZ", "UTC");
    }
}
