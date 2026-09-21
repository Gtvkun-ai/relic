package com.relic.identity;

import java.util.Set;
import java.util.UUID;

/**
 * Public contract để các module tương lai (cart/order) lấy người dùng hiện tại
 * mà không phụ thuộc trực tiếp vào Spring Security/JWT.
 *
 * <p>Đây là ranh giới ownership: Cart chỉ cần biết actorId, không cần biết token
 * được parse như thế nào hay security framework đang dùng loại Authentication nào.</p>
 */
public interface IdentityContext {

    Actor requireCurrentActor();

    record Actor(
            UUID userId,
            String email,
            Set<Role> roles
    ) {
        public Actor {
            roles = Set.copyOf(roles);
        }

        public boolean hasRole(Role role) {
            return roles.contains(role);
        }
    }

    enum Role {
        CUSTOMER,
        MERCHANT,
        ADMIN
    }
}
