package com.relic.catalog.certificate;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CertificateRepository extends JpaRepository<CertificateItem, UUID> {
    Optional<CertificateItem> findByToken(String token);
    List<CertificateItem> findByOrderId(UUID orderId);
    List<CertificateItem> findByOwnerId(UUID ownerId);
    List<CertificateItem> findByProductId(UUID productId);
    long countByProductId(UUID productId);
}

