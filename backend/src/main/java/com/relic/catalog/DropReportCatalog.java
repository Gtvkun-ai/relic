package com.relic.catalog;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Public read contract V13: Ordering không truy vấn trực tiếp bảng drops/certificates của Catalog. */
public interface DropReportCatalog {
    Optional<DropInfo> findDrop(UUID id);
    record DropInfo(UUID productId, String name, int editionSize, Instant opensAt, Instant closesAt,
                    String status, long issuedCertificates) {}
}
