package com.relic.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** V18: scrape không truy vấn DB trực tiếp; snapshot lỗi được đánh dấu NaN thay vì giả vờ backlog bằng 0. */
@Component
@ConditionalOnProperty(name="relic.monitoring.outbox.enabled", havingValue="true")
public class OutboxMetrics {
    private record Snapshot(double pending, double oldestSeconds) {}
    private static final Snapshot UNKNOWN = new Snapshot(Double.NaN, Double.NaN);
    private final JdbcTemplate jdbc;
    private final AtomicReference<Snapshot> notice = new AtomicReference<>(UNKNOWN);
    private final AtomicReference<Snapshot> analytics = new AtomicReference<>(UNKNOWN);
    public OutboxMetrics(DataSource source, MeterRegistry registry) {
        jdbc = new JdbcTemplate(source);
        jdbc.setQueryTimeout(2);
        bind(registry,"notification",notice);
        bind(registry,"analytics",analytics);
    }
    private static void bind(MeterRegistry r, String stream, AtomicReference<Snapshot> ref) {
        var tags = List.of(io.micrometer.core.instrument.Tag.of("stream",stream));
        r.gauge("relic.outbox.pending",tags,ref,v -> v.get().pending());
        r.gauge("relic.outbox.oldest.seconds",tags,ref,v -> v.get().oldestSeconds());
    }
    @Scheduled(fixedDelay=15000, initialDelay=5000)
    public void refresh() {
        read("notification_outbox",notice);
        read("analytics_outbox",analytics);
    }
    private void read(String table, AtomicReference<Snapshot> ref) {
        try {
            // Tên bảng là hằng số nội bộ, không nhận từ HTTP.
            var result = jdbc.queryForObject("select count(*), coalesce(greatest(0, extract(epoch from now()-min(created_at))),0) from "
                    + table + " where published_at is null", (rs,n)->new Snapshot(rs.getLong(1),rs.getDouble(2)));
            ref.set(result == null ? UNKNOWN : result);
        } catch (org.springframework.dao.DataAccessException ex) { ref.set(UNKNOWN); }
    }
}
