package com.relic.catalog.certificate;

import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.identity.IdentityContext;
import com.relic.reporting.ReportPdf;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me/certificates")
@PreAuthorize("hasRole('CUSTOMER')")
public class MyCertificatesController {
    private final CertificateRepository certificates;
    private final ProductRepository products;
    private final IdentityContext identity;
    public MyCertificatesController(CertificateRepository certificates, ProductRepository products, IdentityContext identity) {
        this.certificates = certificates; this.products = products; this.identity = identity;
    }
    public record View(String token, UUID orderId, String productName, String serialNumber, Instant issuedAt) {}
    @GetMapping
    @Transactional(readOnly = true)
    public List<View> list() {
        // Owner lấy từ JWT, không nhận ownerId do client gửi.
        return certificates.findByOwnerId(identity.requireCurrentActor().userId()).stream()
                .sorted(java.util.Comparator.comparing(CertificateItem::getIssuedAt).reversed())
                .map(c -> new View(c.getToken(), c.getOrderId(), products.findById(c.getProductId()).map(p -> p.getName()).orElse("RELIC Edition"), c.getSerialNumber(), c.getIssuedAt())).toList();
    }

    @GetMapping("/{token}/pdf")
    public ResponseEntity<byte[]> download(@PathVariable String token) {
        // Không tin token một mình: chủ sở hữu phải khớp JWT. Trả 404 cho cả token sai và người lạ.
        var ownerId = identity.requireCurrentActor().userId();
        var cert = certificates.findByToken(token)
                .filter(c -> ownerId.equals(c.getOwnerId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chứng nhận"));
        var name = products.findById(cert.getProductId()).map(p -> p.getName()).orElse("RELIC Edition");
        var pdf = ReportPdf.single(ReportPdf.Template.CERTIFICATE, Map.of(
                "PRODUCT", name, "SERIAL", cert.getSerialNumber(),
                "ISSUED", ReportPdf.localTime(cert.getIssuedAt()), "TOKEN", cert.getToken()));
        // Tải lại cùng chứng nhận, không sinh serial hay ghi thêm vào DB.
        return ReportPdf.download("relic-certificate-" + cert.getId() + ".pdf", pdf);
    }
}
