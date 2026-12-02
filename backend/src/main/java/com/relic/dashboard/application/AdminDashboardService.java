package com.relic.dashboard.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read model tổng quan cho trang chính khu quản trị.
 * Dùng SQL tổng hợp trực tiếp để không load toàn bộ entity vào bộ nhớ và giữ tách biệt module.
 */
@Service
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class AdminDashboardService {

    private static final int LOW_STOCK_THRESHOLD = 5;

    private final JdbcTemplate jdbc;

    public AdminDashboardService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record OrdersByStatus(long pending, long confirmed, long cancelled, long total) {}

    public record CurrencyRevenue(String currency, BigDecimal amount, long confirmedOrders) {}

    public record RecentPendingOrder(
            UUID orderId,
            String buyerEmail,
            BigDecimal subtotal,
            String currency,
            int itemCount,
            boolean onlinePaymentStarted,
            Instant createdAt
    ) {}

    public record LowStockProduct(
            UUID productId,
            String slug,
            String name,
            int onHand,
            int reserved,
            int available,
            Integer editionSize,
            boolean initialized
    ) {}

    public record DashboardSummary(
            long activeProducts,
            long archivedProducts,
            OrdersByStatus ordersByStatus,
            List<CurrencyRevenue> confirmedRevenue,
            long totalUsers,
            long activeUsers,
            long suspendedUsers,
            long openDrops,
            long pendingVnpayPayments,
            List<RecentPendingOrder> recentPendingOrders,
            List<LowStockProduct> lowStockProducts
    ) {}

    @Transactional(readOnly = true)
    public DashboardSummary summary() {
        long activeProducts = countLong("select count(*) from products where status = 'ACTIVE'");
        long archivedProducts = countLong("select count(*) from products where status = 'ARCHIVED'");

        long pendingOrders = countLong("select count(*) from orders where status = 'PENDING_CONFIRMATION'");
        long confirmedOrders = countLong("select count(*) from orders where status = 'CONFIRMED'");
        long cancelledOrders = countLong("select count(*) from orders where status = 'CANCELLED'");
        var ordersByStatus = new OrdersByStatus(
                pendingOrders, confirmedOrders, cancelledOrders,
                pendingOrders + confirmedOrders + cancelledOrders
        );

        // Chỉ tính doanh thu đơn CONFIRMED theo từng loại tiền tệ, không cộng lẫn currency.
        List<CurrencyRevenue> confirmedRevenue = jdbc.query("""
                select currency, coalesce(sum(subtotal), 0) as amount, count(*) as order_count
                from orders
                where status = 'CONFIRMED'
                group by currency
                order by currency
                """, (rs, rowNum) -> new CurrencyRevenue(
                rs.getString("currency"),
                rs.getBigDecimal("amount"),
                rs.getLong("order_count")
        ));

        long totalUsers = countLong("select count(*) from user_accounts");
        long activeUsers = countLong("select count(*) from user_accounts where status = 'ACTIVE'");
        long suspendedUsers = countLong("select count(*) from user_accounts where status = 'SUSPENDED'");

        // Drop đang mở = đang LIVE/SCHEDULED và hiện tại nằm trong [opens_at, closes_at).
        long openDrops = countLong("""
                select count(*) from drops
                where status in ('LIVE', 'SCHEDULED')
                  and opens_at <= now()
                  and closes_at > now()
                """);

        long pendingVnpayPayments = countLong("select count(*) from vnpay_payments where status = 'PENDING'");

        List<RecentPendingOrder> recentPendingOrders = jdbc.query("""
                select o.id,
                       coalesce(u.email, '') as buyer_email,
                       o.subtotal,
                       o.currency,
                       coalesce((select sum(oi.quantity) from order_items oi where oi.order_id = o.id), 0) as item_count,
                       o.online_payment_started,
                       o.created_at
                from orders o
                left join user_accounts u on u.id = o.owner_id
                where o.status = 'PENDING_CONFIRMATION'
                order by o.created_at desc
                limit 6
                """, (rs, rowNum) -> {
            Timestamp createdTs = rs.getTimestamp("created_at");
            return new RecentPendingOrder(
                    rs.getObject("id", UUID.class),
                    rs.getString("buyer_email"),
                    rs.getBigDecimal("subtotal"),
                    rs.getString("currency"),
                    rs.getInt("item_count"),
                    rs.getBoolean("online_payment_started"),
                    createdTs == null ? Instant.now() : createdTs.toInstant()
            );
        });

        List<LowStockProduct> lowStockProducts = jdbc.query("""
                select p.id,
                       p.slug,
                       p.name,
                       coalesce(i.on_hand, 0) as on_hand,
                       coalesce(i.reserved, 0) as reserved,
                       coalesce(i.on_hand - i.reserved, 0) as available,
                       p.edition_size,
                       (i.id is not null) as initialized
                from products p
                left join inventory_items i on i.product_id = p.id
                where p.status = 'ACTIVE'
                  and (i.id is null or (i.on_hand - i.reserved) <= ?)
                order by (i.id is not null) asc, coalesce(i.on_hand - i.reserved, -1) asc, p.name asc
                limit 6
                """, (rs, rowNum) -> new LowStockProduct(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getInt("on_hand"),
                rs.getInt("reserved"),
                rs.getInt("available"),
                (Integer) rs.getObject("edition_size"),
                rs.getBoolean("initialized")
        ), LOW_STOCK_THRESHOLD);

        return new DashboardSummary(
                activeProducts,
                archivedProducts,
                ordersByStatus,
                confirmedRevenue,
                totalUsers,
                activeUsers,
                suspendedUsers,
                openDrops,
                pendingVnpayPayments,
                recentPendingOrders,
                lowStockProducts
        );
    }

    private long countLong(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }
}
