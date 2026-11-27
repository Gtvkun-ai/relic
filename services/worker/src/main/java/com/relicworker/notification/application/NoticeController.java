package com.relicworker.notification.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/notice/{owner}")
@org.springframework.context.annotation.Profile("notification")
public class NoticeController {
    private final JdbcTemplate jdbc;
    public NoticeController(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record View(UUID id, UUID orderId, String type, Instant occurredAt, boolean read) {}
    public record Unread(long unread) {}
    @GetMapping
    @Transactional(readOnly = true)
    public List<View> list(@PathVariable UUID owner) {
        return jdbc.query("""
                select id,order_id,notification_type,occurred_at,read_at from notification_intents
                where recipient_user_id=? order by occurred_at desc,id desc limit 100
                """, (rs,n)->new View(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant(),rs.getTimestamp(5)!=null),owner);
    }
    @GetMapping("/unread")
    @Transactional(readOnly = true)
    public Unread unread(@PathVariable UUID owner) {
        return new Unread(jdbc.queryForObject("select count(*) from notification_intents where recipient_user_id=? and read_at is null",Long.class,owner));
    }
    @PatchMapping("/{id}/read")
    @Transactional
    public View markRead(@PathVariable UUID owner,@PathVariable UUID id) {
        // Ownership trong WHERE: không thể đọc/sửa notice bằng ID của tài khoản khác.
        var found = jdbc.query("""
                update notification_intents set read_at=coalesce(read_at,now()) where id=? and recipient_user_id=?
                returning id,order_id,notification_type,occurred_at
                """,(rs,n)->new View(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant(),true),id,owner);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy thông báo");
        return found.getFirst();
    }
}
