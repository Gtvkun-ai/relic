package com.relic.catalog.certificate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "certificates")
public class CertificateItem {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "serial_number", nullable = false, length = 50)
    private String serialNumber;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CertificateItem() {}

    public CertificateItem(UUID id, String token, UUID orderId, UUID productId,
                           UUID ownerId, String serialNumber, Instant issuedAt, Instant createdAt) {
        this.id = id;
        this.token = token;
        this.orderId = orderId;
        this.productId = productId;
        this.ownerId = ownerId;
        this.serialNumber = serialNumber;
        this.issuedAt = issuedAt;
        this.createdAt = createdAt;
    }

    public static CertificateItem issue(UUID orderId, UUID productId, UUID ownerId, String serialNumber) {
        var now = Instant.now();
        var token = UUID.randomUUID().toString().replace("-", "");
        return new CertificateItem(UUID.randomUUID(), token, orderId, productId, ownerId, serialNumber, now, now);
    }

    public UUID getId() { return id; }
    public String getToken() { return token; }
    public UUID getOrderId() { return orderId; }
    public UUID getProductId() { return productId; }
    public UUID getOwnerId() { return ownerId; }
    public String getSerialNumber() { return serialNumber; }
    public Instant getIssuedAt() { return issuedAt; }
    public Instant getCreatedAt() { return createdAt; }
}

