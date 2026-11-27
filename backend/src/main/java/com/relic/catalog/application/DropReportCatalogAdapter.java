package com.relic.catalog.application;

import com.relic.catalog.DropReportCatalog;
import com.relic.catalog.drop.DropRepository;
import com.relic.catalog.certificate.CertificateRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
import java.util.UUID;

@Component
class DropReportCatalogAdapter implements DropReportCatalog {
    private final DropRepository drops;
    private final CertificateRepository certificates;
    DropReportCatalogAdapter(DropRepository drops, CertificateRepository certificates) {
        this.drops = drops; this.certificates = certificates;
    }
    @Override @Transactional(readOnly = true)
    public Optional<DropInfo> findDrop(UUID id) {
        return drops.findById(id).map(d -> new DropInfo(d.getProductId(), d.getName(), d.getEditionSize(),
                d.getOpensAt(), d.getClosesAt(), d.getStatus(), certificates.countByProductId(d.getProductId())));
    }
}
