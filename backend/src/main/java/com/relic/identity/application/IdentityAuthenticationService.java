package com.relic.identity.application;

import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.application.IdentityModels.AuthResult;
import com.relic.identity.domain.UserAccount;
import com.relic.identity.infrastructure.UserAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class IdentityAuthenticationService {

    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokenService;

    public IdentityAuthenticationService(
            UserAccountRepository accounts,
            PasswordEncoder passwordEncoder,
            JwtTokenService tokenService
    ) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional
    public AuthResult register(String rawEmail, String rawPassword) {
        var email = UserAccount.normalizeEmail(rawEmail);
        if (accounts.existsByEmail(email)) {
            throw IdentityException.emailAlreadyExists();
        }

        var account = UserAccount.register(email, passwordEncoder.encode(rawPassword));
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException raceOnUniqueEmail) {
            // Hai request đăng ký cùng email có thể cùng pass existsByEmail.
            // Unique constraint DB mới là lớp bảo vệ cuối cùng.
            throw IdentityException.emailAlreadyExists();
        }

        return authenticated(account);
    }

    @Transactional(readOnly = true)
    public AuthResult login(String rawEmail, String rawPassword) {
        var email = UserAccount.normalizeEmail(rawEmail);
        var account = accounts.findByEmail(email)
                .filter(UserAccount::isActive)
                .orElseThrow(this::invalidCredentials);

        // Cố ý dùng cùng một lỗi cho email không tồn tại / password sai / account disabled
        // để API không trở thành công cụ dò tài khoản.
        if (account.getPasswordHash() == null
                || !passwordEncoder.matches(rawPassword, account.getPasswordHash())) {
            throw invalidCredentials();
        }

        return authenticated(account);
    }

    @Transactional(readOnly = true)
    public AccountView account(UUID accountId) {
        return accounts.findById(accountId)
                .map(AccountView::from)
                .orElseThrow(IdentityException::accountNotFound);
    }

    AuthResult authenticated(UserAccount account) {
        var token = tokenService.issue(account);
        return new AuthResult(
                "Bearer",
                token.value(),
                token.expiresInSeconds(),
                AccountView.from(account)
        );
    }

    private BadCredentialsException invalidCredentials() {
        return new BadCredentialsException("Invalid email or password");
    }
}
