package com.relic.identity.application;

import com.relic.identity.domain.UserAccount;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** DTO application-level; API không trả JPA entity trực tiếp. */
public final class IdentityModels {

    private IdentityModels() {
    }

    public record AccountView(
            UUID id,
            String email,
            String status,
            List<String> roles
    ) {
        public static AccountView from(UserAccount account) {
            var roleNames = account.getRoles().stream()
                    .map(Enum::name)
                    .sorted(Comparator.naturalOrder())
                    .toList();
            return new AccountView(
                    account.getId(),
                    account.getEmail(),
                    account.getStatus().name(),
                    roleNames
            );
        }
    }

    public record AuthResult(
            String tokenType,
            String accessToken,
            long expiresInSeconds,
            AccountView account
    ) {
    }

    public record AccountPage(
            List<AccountView> items,
            int page,
            int size,
            long totalItems,
            int totalPages
    ) {
    }
}
