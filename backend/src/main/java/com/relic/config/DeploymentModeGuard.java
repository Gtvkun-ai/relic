package com.relic.config;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** V16: không cho consumer cũ ghi projection Core sau khi đã chuyển quyền sở hữu dữ liệu. */
@Component
@Profile("!test")
public class DeploymentModeGuard implements SmartInitializingSingleton {
    private final JdbcTemplate jdbc;
    private final boolean split;
    private final Environment environment;
    public DeploymentModeGuard(JdbcTemplate jdbc,@Value("${relic.services.split:false}") boolean split, Environment environment) {
        this.jdbc=jdbc; this.split=split; this.environment=environment;
    }
    @Override public void afterSingletonsInstantiated() {
        if (split != environment.acceptsProfiles(Profiles.of("microservices")))
            throw new IllegalStateException("Cấu hình split phải khớp profile microservices");
        String actual=jdbc.queryForObject("select mode from relic_deployment_mode where id=1",String.class);
        if (!(split?"microservices":"monolith").equals(actual))
            throw new IllegalStateException("Chế độ DB không khớp profile Core; xem hướng dẫn cutover V16");
    }
}
