package com.relic.catalog.certificate;

import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.identity.IdentityContext;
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
}
