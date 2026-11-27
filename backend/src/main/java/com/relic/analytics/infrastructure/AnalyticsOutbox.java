package com.relic.analytics.infrastructure;

import com.relic.analytics.application.AnalyticsEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AnalyticsOutbox {
    private final JdbcTemplate jdbc;
    public AnalyticsOutbox(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(AnalyticsEvent event) {
        // Unique event_id vừa chống refresh view vừa bảo vệ retry của dòng đơn hàng.
        jdbc.update("""
                insert into analytics_outbox(event_id,product_id,payload) values (?,?,?)
                on conflict(event_id) do nothing
                """, event.eventId(), event.productId(), event.encode());
    }
}
