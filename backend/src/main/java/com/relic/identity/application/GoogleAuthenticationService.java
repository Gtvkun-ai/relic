package com.relic.identity.application;

import com.relic.identity.IdentityContext;
import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.application.IdentityModels.AuthResult;
import com.relic.identity.domain.GoogleIdentity;
import com.relic.identity.domain.UserAccount;
import com.relic.identity.infrastructure.GoogleIdentityRepository;
import com.relic.identity.infrastructure.UserAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleAuthenticationService {

    private final GoogleIdTokenVerifier verifier;
    private final GoogleIdentityRepository googleIdentities;
    private final UserAccountRepository accounts;
    private final IdentityAuthenticationService localAuth;
    private final IdentityContext identityContext;

    public GoogleAuthenticationService(
            GoogleIdTokenVerifier verifier,
            GoogleIdentityRepository googleIdentities,
            UserAccountRepository accounts,
            IdentityAuthenticationService localAuth,
            IdentityContext identityContext
    ) {
        this.verifier = verifier;
        this.googleIdentities = googleIdentities;
        this.accounts = accounts;
        this.localAuth = localAuth;
        this.identityContext = identityContext;
    }

    @Transactional
    public AuthResult signIn(String idToken) {
        var google = verifier.verify(idToken);
        var linked = googleIdentities.findById(google.subject());
        if (linked.isPresent()) {
            var account = linked.get().getAccount();
            if (!account.isActive()) {
                throw new BadCredentialsException("Account not available");
            }
            // Existing roles and stable internal account ID are preserved.
            return localAuth.authenticated(account);
        }

        // NEVER silently join by email: a non-Gmail verified address can change ownership.
        String email = UserAccount.normalizeEmail(google.email());
        if (accounts.existsByEmail(email)) {
            throw IdentityException.googleEmailAlreadyRegistered();
        }
        try {
            var account = accounts.saveAndFlush(UserAccount.registerGoogle(email));
            googleIdentities.saveAndFlush(new GoogleIdentity(google.subject(), account));
            return localAuth.authenticated(account);
        } catch (DataIntegrityViolationException race) {
            throw IdentityException.googleAlreadyLinked();
        }
    }

    /** Explicitly link a verified Google identity to an authenticated LOCAL account. */
    @Transactional
    public AccountView link(String idToken) {
        var actor = identityContext.requireCurrentActor();
        var google = verifier.verify(idToken);
        var account = accounts.findById(actor.userId())
                .filter(UserAccount::isActive)
                .orElseThrow(IdentityException::accountNotFound);
        if (!account.getEmail().equals(UserAccount.normalizeEmail(google.email()))) {
            throw new BadCredentialsException("Google email does not match your account");
        }
        var existing = googleIdentities.findById(google.subject());
        if (existing.isPresent()) {
            if (existing.get().getAccount().getId().equals(account.getId())) {
                return AccountView.from(account); // idempotent same-account link
            }
            throw IdentityException.googleAlreadyLinked();
        }
        if (googleIdentities.existsByAccount_Id(account.getId())) {
            throw IdentityException.googleAlreadyLinked();
        }
        try {
            googleIdentities.saveAndFlush(new GoogleIdentity(google.subject(), account));
        } catch (DataIntegrityViolationException race) {
            throw IdentityException.googleAlreadyLinked();
        }
        return AccountView.from(account);
    }
}
