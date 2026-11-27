package com.relicworker;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Chặn chạy consumer trên database trống trước khi chuyển lịch sử (offset cũ đã được ACK). */
@Component
public class CutoverGuard implements SmartInitializingSingleton {
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final Environment environment;
    private final String role;
    public CutoverGuard(JdbcTemplate jdbc,@Value("${RELIC_CONSUMERS_ENABLED:true}") boolean enabled,
            Environment environment,@Value("${RELIC_WORKER_ROLE}") String role) {
        this.jdbc=jdbc; this.enabled=enabled; this.environment=environment; this.role=role;
    }
    @Override public void afterSingletonsInstantiated() {
        var profiles=java.util.List.of(environment.getActiveProfiles());
        if (!(role.equals("notification") || role.equals("analytics")) || !profiles.contains(role)
                || (profiles.contains("notification") && profiles.contains("analytics")))
            throw new IllegalStateException("Worker role/profile không hợp lệ");
        // Flyway đã hoàn thành trong giai đoạn khởi tạo singleton; listener lifecycle bắt đầu sau đây.
        if (enabled && !Long.valueOf(1).equals(jdbc.queryForObject("select count(*) from v16_cutover where id=1",Long.class)))
            throw new IllegalStateException("Chưa cutover V15: chạy script infra/v16_cutover.py trước");
    }
}
