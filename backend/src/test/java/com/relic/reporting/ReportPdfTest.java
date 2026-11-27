package com.relic.reporting;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Test Jasper thật, không mock PDF engine. Kiểm tra tiếng Việt và phân trang. */
class ReportPdfTest {
    @Test
    void certificateRendersVietnameseAndSerial() throws Exception {
        var pdf = ReportPdf.single(ReportPdf.Template.CERTIFICATE, Map.of("PRODUCT", "Rồng vàng phiên bản giới hạn",
                "SERIAL", "027/100", "ISSUED", "27/11/2026 12:00:00 (UTC+7)", "TOKEN", "test-token"));
        var reader = new PdfReader(pdf);
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("027/100", "test-token", "Rồng vàng phiên bản giới hạn");
        } finally { reader.close(); }
    }

    @Test
    void emptyRevenueStillHasOnePageWithZeroTotal() throws Exception {
        var pdf = ReportPdf.table(ReportPdf.Template.REVENUE, Map.of("PERIOD", "2026-11-01 đến 2026-11-27", "COUNT", 0L,
                "TOTAL", "0 (không có đơn xác nhận)", "GENERATED", "27/11/2026"), List.of());
        var reader = new PdfReader(pdf);
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Số đơn đã xác nhận: 0");
        } finally { reader.close(); }
    }

    @Test
    void revenueWithManyRowsPaginatesWithoutDroppingLastDay() throws Exception {
        List<Map<String, ?>> rows = new ArrayList<>();
        for (int i = 0; i < 80; i++) rows.add(Map.of("day", "row-" + i, "currency", "VND", "count", 1L, "amount", BigDecimal.TEN));
        var pdf = ReportPdf.table(ReportPdf.Template.REVENUE, Map.of("PERIOD", "Test phân trang", "COUNT", 80L,
                "TOTAL", "800 VND", "GENERATED", "27/11/2026"), rows);
        var reader = new PdfReader(pdf);
        try {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(reader.getNumberOfPages())).contains("row-79");
        } finally { reader.close(); }
    }

    @Test
    void dropIncludesActualUnitsAndIssuanceSeparately() throws Exception {
        List<Map<String, ?>> rows = List.of(Map.of("currency", "VND", "count", 2L, "amount", BigDecimal.valueOf(200)));
        var pdf = ReportPdf.table(ReportPdf.Template.DROP, Map.of("NAME", "Bộ sưu tập", "PERIOD", "Test", "GENERATED", "27/11/2026",
                "STATUS", "LIVE", "CAP", 5, "COUNT", 2L, "RATE", "40.0%", "ISSUED", 3L), rows);
        var reader = new PdfReader(pdf);
        try { assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("40.0%", "VND", "200.00"); }
        finally { reader.close(); }
    }
}
