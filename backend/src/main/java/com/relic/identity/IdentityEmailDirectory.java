package com.relic.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Contract nội bộ để các module khác tra cứu email người dùng, không đọc bảng Identity trực tiếp. */
public interface IdentityEmailDirectory {

    Optional<String> activeEmail(UUID userId);

    default Optional<String> emailOf(UUID userId) {
        return activeEmail(userId);
    }

    default Map<UUID, String> emailsOf(Collection<UUID> userIds) {
        return Map.of();
    }
}
