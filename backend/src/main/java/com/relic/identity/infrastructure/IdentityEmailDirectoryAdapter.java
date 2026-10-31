package com.relic.identity.infrastructure;

import com.relic.identity.IdentityEmailDirectory;
import org.springframework.stereotype.Component;
import java.util.Optional;
import java.util.UUID;

@Component
class IdentityEmailDirectoryAdapter implements IdentityEmailDirectory {
    private final UserAccountRepository users;
    IdentityEmailDirectoryAdapter(UserAccountRepository users) { this.users = users; }
    public Optional<String> activeEmail(UUID userId) {
        return users.findById(userId).filter(user -> user.isActive()).map(user -> user.getEmail());
    }
}
