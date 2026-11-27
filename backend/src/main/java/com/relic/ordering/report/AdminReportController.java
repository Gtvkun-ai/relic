package com.relic.ordering.report;

import com.relic.reporting.ReportPdf;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/admin/reports")
@PreAuthorize("hasRole('ADMIN')") // Báo cáo toàn hệ thống; Merchant không tự động có quyền xem.
public class AdminReportController {
    private final SalesReportQuery query;
    public AdminReportController(SalesReportQuery query) { this.query = query; }

    @GetMapping("/revenue/pdf")
    public ResponseEntity<byte[]> revenue(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var data = query.revenue(from, to);
        List<Map<String, ?>> rows = new ArrayList<>();
        Map<String, BigDecimal> totals = new TreeMap<>();
        for (var r : data) {
            rows.add(Map.of("day", r.day().toString(), "currency", r.currency(), "count", r.orders(), "amount", r.amount()));
            totals.merge(r.currency(), r.amount(), BigDecimal::add);
        }
        String totalText = totals.isEmpty() ? "0 (không có đơn xác nhận)" : totals.entrySet().stream()
                .map(e -> e.getValue().toPlainString() + " " + e.getKey()).collect(java.util.stream.Collectors.joining(" | "));
        var pdf = ReportPdf.table(ReportPdf.Template.REVENUE, Map.of("PERIOD", from + " đến " + to + " (UTC+7)",
                "GENERATED", ReportPdf.localTime(Instant.now()), "TOTAL", totalText,
                "COUNT", data.stream().mapToLong(SalesReportQuery.RevenueRow::orders).sum()), rows);
        return ReportPdf.download("relic-revenue-" + from + "-" + to + ".pdf", pdf);
    }

    @GetMapping("/drops/{id}/pdf")
    public ResponseEntity<byte[]> drop(@PathVariable UUID id) {
        var data = query.drop(id);
        var d = data.drop();
        long units = data.rows().stream().mapToLong(SalesReportQuery.DropRow::confirmedUnits).sum();
        List<Map<String, ?>> rows = new ArrayList<>();
        for (var r : data.rows()) rows.add(Map.of("currency", r.currency(), "count", r.confirmedUnits(), "amount", r.amount()));
        var rate = String.format(Locale.ROOT, "%.1f%%", units * 100.0 / d.editionSize());
        var pdf = ReportPdf.table(ReportPdf.Template.DROP, Map.of("NAME", d.name(),
                "PERIOD", ReportPdf.localTime(d.opensAt()) + " — " + ReportPdf.localTime(d.closesAt()),
                "GENERATED", ReportPdf.localTime(Instant.now()), "STATUS", d.status(),
                "CAP", d.editionSize(), "COUNT", units, "RATE", rate, "ISSUED", d.issuedCertificates()), rows);
        return ReportPdf.download("relic-drop-" + id + ".pdf", pdf);
    }
}
