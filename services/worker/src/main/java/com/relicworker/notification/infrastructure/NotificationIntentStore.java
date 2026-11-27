package com.relicworker.notification.infrastructure;

import com.relicworker.notification.application.NotificationIntentType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Persistence adapter rất nhỏ cho notification intent.
 *
 * <h2>Tại sao V6 dùng JDBC thay vì JPA entity?</h2>
 * <p>Intent hiện chỉ là một append-like projection phục vụ integration/event demo, chưa có aggregate behavior.
 * JDBC giữ code rõ và đặc biệt cho phép dùng PostgreSQL {@code ON CONFLICT DO NOTHING} để đạt idempotency
 * atomic ở database.</p>
 *
 * <h2>Idempotency quan trọng hơn "exactly once"</h2>
 * <p>Event Publication Registry có nhiệm vụ đảm bảo publication có thể được retry/resubmit. Điều đó đồng nghĩa
 * consumer phải giả định cùng một event CÓ THỂ được giao nhiều lần. Ta không dựa vào check-then-insert kiểu:</p>
 * <pre>
 * if (!exists(eventId)) { insert(); }
 * </pre>
 * <p>vì hai thread có thể cùng qua {@code exists}. Thay vào đó unique constraint + ON CONFLICT tạo hàng rào
 * atomic ngay tại PostgreSQL.</p>
 */
@org.springframework.context.annotation.Profile("notification")
@Repository
public class NotificationIntentStore {

    private final JdbcTemplate jdbc;

    public NotificationIntentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Materialize đúng tối đa một intent cho một event/type.
     *
     * @return true nếu lần gọi này thực sự insert; false nếu event đã được xử lý trước đó
     */
    public boolean record(
            UUID sourceEventId,
            UUID orderId,
            UUID recipientUserId,
            NotificationIntentType type,
            Instant occurredAt
    ) {
        var affected = jdbc.update("""
                insert into notification_intents(
                    id,
                    source_event_id,
                    order_id,
                    recipient_user_id,
                    notification_type,
                    status,
                    occurred_at,
                    created_at
                ) values (?, ?, ?, ?, ?, 'PENDING', ?, ?)
                on conflict (source_event_id, notification_type) do nothing
                """,
                UUID.randomUUID(),
                sourceEventId,
                orderId,
                recipientUserId,
                type.name(),
                occurredAt != null ? Timestamp.from(occurredAt) : null,
                Timestamp.from(Instant.now())
        );
        return affected == 1;
    }
}
