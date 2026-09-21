package com.relic.identity.infrastructure;

import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bootstrap ADMIN chỉ dành cho local demo và chỉ chạy khi developer chủ động truyền cả email + password.
 * Repo không chứa mật khẩu admin mặc định.
 */
@Component
@Profile("local")
public class LocalAdminBootstrap implements ApplicationRunner {

    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public LocalAdminBootstrap(
            UserAccountRepository accounts,
            PasswordEncoder passwordEncoder,
            @Value("${relic.identity.bootstrap-admin-email:}") String email,
            @Value("${relic.identity.bootstrap-admin-password:}") String password
    ) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }

        var normalizedEmail = UserAccount.normalizeEmail(email);
        if (accounts.existsByEmail(normalizedEmail)) {
            return;
        }

        var admin = UserAccount.register(normalizedEmail, passwordEncoder.encode(password));
        admin.grantRole(UserRole.ADMIN);
        accounts.save(admin);
    }
}
