package com.relic.ordering.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Snapshot đã revalidate tại checkout; khác snapshot tạm thời nằm trong Cart. */
public record OrderLineSnapshot(
        UUID productId,
        String slug,
        String name,
        BigDecimal unitPrice,
        String currency,
        int quantity
) {
}
