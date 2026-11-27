package com.relic.notification.application;

import com.relic.identity.IdentityContext;
import com.relic.config.InternalServiceClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me/notices")
@PreAuthorize("hasRole('CUSTOMER')")
public class NoticeController {
    private final JdbcTemplate jdbc;
    private final IdentityContext identity;
    private final InternalServiceClient remote;
    public NoticeController(JdbcTemplate jdbc, IdentityContext identity,
            @Value("${relic.services.split:false}") boolean split,
            @Value("${relic.services.notification-url:}") String url,
            @Value("${relic.services.notification-token:}") String token,
            ObjectProvider<RestClient.Builder> builders, ObjectProvider<MeterRegistry> meters) {
        this.jdbc = jdbc; this.identity = identity;
        this.remote = split ? new InternalServiceClient(url,token,builders.getIfAvailable(RestClient::builder),meters.getIfAvailable(),"notification") : null;
    }
    public record View(UUID id, UUID orderId, String type, Instant occurredAt, boolean read) {}
    public record Unread(long unread) {}
    @GetMapping
    @Transactional(readOnly = true)
    public List<View> list() {
        if (remote != null) return List.of(remote.get("/internal/v1/notice/{owner}",View[].class,identity.requireCurrentActor().userId()));
        return jdbc.query("""
                select id,order_id,notification_type,occurred_at,read_at from notification_intents
                where recipient_user_id=? order by occurred_at desc,id desc limit 100
                """, (rs,n)->new View(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant(),rs.getTimestamp(5)!=null),identity.requireCurrentActor().userId());
    }
    @GetMapping("/unread")
    @Transactional(readOnly = true)
    public Unread unread() {
        if (remote != null) return remote.get("/internal/v1/notice/{owner}/unread",Unread.class,identity.requireCurrentActor().userId());
        return new Unread(jdbc.queryForObject("select count(*) from notification_intents where recipient_user_id=? and read_at is null",Long.class,identity.requireCurrentActor().userId()));
    }
    @PatchMapping("/{id}/read")
    @Transactional
    public View markRead(@PathVariable UUID id) {
        var owner = identity.requireCurrentActor().userId();
        if (remote != null) return remote.patch("/internal/v1/notice/{owner}/{id}/read",View.class,owner,id);
        // Ownership trong WHERE: không thể đọc/sửa notice bằng ID của tài khoản khác.
        var found = jdbc.query("""
                update notification_intents set read_at=coalesce(read_at,now()) where id=? and recipient_user_id=?
                returning id,order_id,notification_type,occurred_at
                """,(rs,n)->new View(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant(),true),id,owner);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy thông báo");
        return found.getFirst();
    }
}
