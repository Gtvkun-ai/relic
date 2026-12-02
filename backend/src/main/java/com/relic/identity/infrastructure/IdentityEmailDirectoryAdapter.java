package com.relic.identity.infrastructure;

import com.relic.identity.IdentityEmailDirectory;
import com.relic.identity.domain.UserAccount;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
class IdentityEmailDirectoryAdapter implements IdentityEmailDirectory {
    private final UserAccountRepository users;

    IdentityEmailDirectoryAdapter(UserAccountRepository users) {
        this.users = users;
    }

    @Override
    public Optional<String> activeEmail(UUID userId) {
        return users.findById(userId).filter(UserAccount::isActive).map(UserAccount::getEmail);
    }

    @Override
    public Optional<String> emailOf(UUID userId) {
        return users.findById(userId).map(UserAccount::getEmail);
    }

    @Override
    public Map<UUID, String> emailsOf(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return users.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getEmail, (a, b) -> a));
    }
}
