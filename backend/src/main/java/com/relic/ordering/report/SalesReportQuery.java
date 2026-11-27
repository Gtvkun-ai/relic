package com.relic.ordering.report;

import com.relic.catalog.DropReportCatalog;
import com.relic.reporting.ReportPdf;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Read model báo cáo: dùng SQL tổng hợp trên bảng Ordering, không load toàn bộ order entity vào RAM. */
@Service
public class SalesReportQuery {
    private final JdbcTemplate jdbc;
    private final DropReportCatalog catalog;
    public SalesReportQuery(JdbcTemplate jdbc, DropReportCatalog catalog) { this.jdbc = jdbc; this.catalog = catalog; }
    public record RevenueRow(LocalDate day, String currency, long orders, BigDecimal amount) {}
    public record DropRow(String currency, long confirmedUnits, BigDecimal amount) {}
    public record DropSnapshot(DropReportCatalog.DropInfo drop, List<DropRow> rows) {}

    @Transactional(readOnly = true)
    public List<RevenueRow> revenue(LocalDate from, LocalDate to) {
        // Khoảng nửa mở [from 00:00, to+1 00:00), ngày theo Việt Nam; tối đa 366 ngày.
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 365
                || from.getYear() < 2000 || to.getYear() > 2100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khoảng ngày phải hợp lệ và tối đa 366 ngày");
        }
        var start = Timestamp.from(from.atStartOfDay(ReportPdf.BUSINESS_ZONE).toInstant());
        var end = Timestamp.from(to.plusDays(1).atStartOfDay(ReportPdf.BUSINESS_ZONE).toInstant());
        // Chỉ đơn CONFIRMED, sử dụng giá snapshot lúc đặt hàng; không cộng chung các loại tiền.
        return jdbc.query("""
                select (confirmed_at at time zone 'Asia/Ho_Chi_Minh')::date as day,
                       currency, count(*) as orders, sum(subtotal) as amount
                from orders where status='CONFIRMED' and confirmed_at >= ? and confirmed_at < ?
                group by 1, 2 order by 1, 2
                """, (rs, n) -> new RevenueRow(rs.getObject("day", LocalDate.class), rs.getString("currency"),
                rs.getLong("orders"), rs.getBigDecimal("amount")), start, end);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DropSnapshot drop(UUID id) {
        var drop = catalog.findDrop(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy Drop"));
        // Đơn đặt trong cửa sổ Drop (kể cả xác nhận sau khi đóng). Không tính đơn pending/hủy.
        var rows = jdbc.query("""
                select i.currency, sum(i.quantity) as units, sum(i.unit_price*i.quantity) as amount
                from order_items i join orders o on o.id=i.order_id
                where i.product_id=? and o.status='CONFIRMED' and o.created_at>=? and o.created_at<?
                group by i.currency order by i.currency
                """, (rs, n) -> new DropRow(rs.getString("currency"), rs.getLong("units"), rs.getBigDecimal("amount")),
                drop.productId(), Timestamp.from(drop.opensAt()), Timestamp.from(drop.closesAt()));
        return new DropSnapshot(drop, rows);
    }
}
