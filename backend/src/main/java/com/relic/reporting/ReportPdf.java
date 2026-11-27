package com.relic.reporting;

import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** V13: compile JRXML -> fill bằng dữ liệu đã xác thực -> export PDF. Không nhận template từ client. */
public final class ReportPdf {
    public enum Template {
        CERTIFICATE("certificate"), REVENUE("revenue"), DROP("drop-performance");
        private final String file;
        Template(String file) { this.file = file; }
    }
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(BUSINESS_ZONE);
    private static final Map<Template, JasperReport> COMPILED = new ConcurrentHashMap<>();
    private ReportPdf() {}

    public static String localTime(Instant instant) { return DATE_TIME.format(instant) + " (UTC+7)"; }

    private static JasperReport compile(Template template) {
        // Chỉ cache template đã compile, tuyệt đối không cache PDF chứa dữ liệu người dùng.
        try (InputStream in = ReportPdf.class.getResourceAsStream("/reports/" + template.file + ".jrxml")) {
            if (in == null) throw new IllegalStateException("Thiếu mẫu báo cáo: " + template.file);
            return JasperCompileManager.compileReport(in);
        } catch (Exception e) {
            throw new IllegalStateException("Không biên dịch được mẫu PDF: " + template.file, e);
        }
    }

    public static byte[] single(Template template, Map<String, Object> params) {
        return render(template, params, new JREmptyDataSource(1));
    }

    public static byte[] table(Template template, Map<String, Object> params, Collection<Map<String, ?>> rows) {
        return render(template, params, new JRMapCollectionDataSource(rows));
    }

    private static byte[] render(Template template, Map<String, Object> params, JRDataSource data) {
        try {
            var report = COMPILED.computeIfAbsent(template, ReportPdf::compile);
            var fillParams = new HashMap<>(params);
            fillParams.put(JRParameter.REPORT_LOCALE, Locale.US); // Dấu phân cách số nhất quán giữa môi trường.
            fillParams.put(JRParameter.REPORT_TIME_ZONE, TimeZone.getTimeZone(BUSINESS_ZONE));
            var print = JasperFillManager.fillReport(report, fillParams, data);
            return JasperExportManager.exportReportToPdf(print);
        } catch (JRException e) {
            throw new IllegalStateException("Không tạo được PDF RELIC", e);
        }
    }

    public static ResponseEntity<byte[]> download(String fileName, byte[] pdf) {
        // JWT bảo vệ endpoint; no-store tránh proxy/browser cache nhầm báo cáo riêng tư.
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore()).body(pdf);
    }
}
