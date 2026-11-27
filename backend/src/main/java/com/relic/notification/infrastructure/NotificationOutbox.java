package com.relic.notification.infrastructure;

import com.relic.notification.application.NoticeEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationOutbox {
    private final JdbcTemplate jdbc;
    public NotificationOutbox(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void enqueue(NoticeEvent event) {
        // Listener Modulith có thể chạy lại; cùng eventId chỉ có tối đa một hàng (kể cả đã gửi).
        jdbc.update("insert into notification_outbox(event_id,payload) values (?,?) on conflict(event_id) do nothing",
                event.eventId(), event.encode());
    }
}
