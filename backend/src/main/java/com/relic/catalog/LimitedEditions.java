package com.relic.catalog;

import java.time.Instant;
import java.util.UUID;

/** Contract công khai: Ordering không truy cập repository nội bộ Catalog. */
public interface LimitedEditions {
    /** Khóa hàng Product đến cuối transaction; các caller khóa theo thứ tự UUID. */
    java.util.Optional<Policy> lockPolicy(UUID productId);
    void issue(UUID productId, UUID orderId, UUID ownerId, int quantity);

    record Policy(Integer editionSize, Integer accountLimit, Instant opensAt, Instant closesAt, boolean enabled) {
        public boolean canCheckout(Instant now) {
            return enabled && (opensAt == null || (!now.isBefore(opensAt) && now.isBefore(closesAt)));
        }
    }
}
