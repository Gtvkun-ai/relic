package com.relicworker.notification.application;

import com.relicworker.notification.application.IdentityEmailDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Worker đọc notification_intents tồn tại từ V6 và gửi SMTP khi bật cấu hình.
 * PostgreSQL SKIP LOCKED ngăn gửi trùng giữa các instance đang chạy; nếu crash sau SMTP
 * nhưng trước DB commit thì vẫn có thể gửi lặp (at-least-once): không tự nhận exactly once.
 */
@org.springframework.context.annotation.Profile("notification")
@Component
public class NotificationEmailDispatch {
    private static final Logger log = LoggerFactory.getLogger(NotificationEmailDispatch.class);
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final IdentityEmailDirectory directory;
    private final boolean enabled;
    private final String sender;

    public NotificationEmailDispatch(JdbcTemplate jdbc, JavaMailSender mail,
            IdentityEmailDirectory directory,
            @Value("${relic.mail.enabled:false}") boolean enabled,
            @Value("${RELIC_CONSUMERS_ENABLED:true}") boolean consumersEnabled,
            @Value("${relic.mail.from:no-reply@relic.local}") String sender) {
        this.jdbc = jdbc; this.mail = mail; this.directory = directory;
        this.enabled = enabled && consumersEnabled; this.sender = sender;
    }

    @Scheduled(fixedDelayString = "${RELIC_EMAIL_DISPATCH_INTERVAL_MS:15000}")
    @Transactional
    public void dispatch() {
        if (!enabled) return;
        var intents = jdbc.query("""
                select id, recipient_user_id, order_id, notification_type, attempts
                from notification_intents
                where status = 'PENDING' and next_attempt_at <= now()
                order by created_at limit 10 for update skip locked
                """, (rs, n) -> new EmailIntent(
                rs.getObject("id", UUID.class), rs.getObject("recipient_user_id", UUID.class),
                rs.getObject("order_id", UUID.class), rs.getString("notification_type"), rs.getInt("attempts")));
        for (var intent : intents) {
            try {
                var address = directory.activeEmail(intent.userId());
                if (address.isEmpty()) {
                    fail(intent, "RECIPIENT_NOT_ACTIVE");
                    continue;
                }
                var message = new SimpleMailMessage();
                message.setTo(address.get());
                message.setFrom(sender);
                message.setSubject(subject(intent.kind()));
                message.setText(body(intent.kind(), intent.orderId()));
                mail.send(message);
                jdbc.update("update notification_intents set status = 'SENT', sent_at = now(), attempts = attempts + 1 where id = ?", intent.id());
            } catch (RuntimeException ex) {
                log.warn("SMTP sending failed for notificationId={}, attempt={}", intent.id(), intent.attempts() + 1);
                fail(intent, "SMTP_FAILURE");
            }
        }
    }
    private void fail(EmailIntent intent, String reason) {
        int next = intent.attempts() + 1;
        if (next >= 5) {
            jdbc.update("update notification_intents set status = 'FAILED', attempts = ? where id = ?", next, intent.id());
        } else {
            var backoff = Instant.now().plus(Math.min(60L, 1L << next), ChronoUnit.MINUTES);
            jdbc.update("update notification_intents set attempts = ?, next_attempt_at = ? where id = ?",
                    next, Timestamp.from(backoff), intent.id());
        }
    }
    private String subject(String kind) {
        return switch (kind) {
            case "ORDER_CONFIRMED" -> "RELIC | Xac nhan don hang";
            case "ORDER_CANCELLED" -> "RELIC | Don hang da huy";
            default -> "RELIC | Da tiep nhan don hang";
        };
    }
    private String body(String kind, UUID orderId) {
        return switch (kind) {
            case "ORDER_CONFIRMED" -> "Don hang " + orderId + " đã được xác nhận. Nếu có vật phẩm giới hạn, hãy mở mục Chứng nhận trong tài khoản RELIC. Cảm ơn bạn đã ủng hộ RELIC.";
            case "ORDER_CANCELLED" -> "Don hang " + orderId + " da huy, so luong giu hang se duoc giai phong.";
            default -> "RELIC da tiep nhan don hang " + orderId + ". Don hang chua duoc thanh toan cho den khi he thong xac nhan.";
        };
    }
    private record EmailIntent(UUID id, UUID userId, UUID orderId, String kind, int attempts) {}
}
