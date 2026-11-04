package com.relic.catalog.certificate;

import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/certificates")
public class CertificateController {

    private final CertificateRepository certificates;
    private final ProductRepository products;

    public CertificateController(CertificateRepository certificates, ProductRepository products) {
        this.certificates = certificates;
        this.products = products;
    }

    public record CertificateView(
            String token,
            UUID orderId,
            String productName,
            String productSlug,
            String serialNumber,
            Instant issuedAt,
            boolean verified
    ) {}

    @GetMapping("/{token}")
    @Transactional(readOnly = true)
    public CertificateView verifyCertificate(@PathVariable String token) {
        var cert = certificates.findByToken(token)
                .orElseThrow(() -> new IllegalArgumentException("Certificate not found or invalid"));

        var product = products.findById(cert.getProductId()).orElse(null);
        String name = product != null ? product.getName() : "RELIC Edition";
        String slug = product != null ? product.getSlug() : "";

        return new CertificateView(
                cert.getToken(),
                cert.getOrderId(),
                name,
                slug,
                cert.getSerialNumber(),
                cert.getIssuedAt(),
                true
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public java.util.Map<String, String> handleNotFound(IllegalArgumentException ex) {
        return java.util.Map.of("code", "CERTIFICATE_NOT_FOUND", "message", ex.getMessage());
    }
}

