package com.relic.identity.application;

import com.relic.identity.IdentityContext;
import com.relic.identity.application.IdentityModels.AccountPage;
import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.domain.AccountStatus;
import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

@Service
public class IdentityAdminService {

    private final UserAccountRepository accounts;
    private final IdentityContext identityContext;

    public IdentityAdminService(UserAccountRepository accounts, IdentityContext identityContext) {
        this.accounts = accounts;
        this.identityContext = identityContext;
    }

    /** Chỉ admin có thể cấp MERCHANT; không nhận role tùy ý từ payload. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public AccountView grantMerchant(UUID userId) {
        var user = accounts.findById(userId)
                .orElseThrow(IdentityException::accountNotFound);
        if (!user.isActive()) {
            throw new IllegalStateException("Disabled or suspended user cannot be promoted");
        }
        user.grantRole(UserRole.MERCHANT);
        return AccountView.from(accounts.save(user));
    }

    /**
     * Gỡ quyền MERCHANT của tài khoản (giữ nguyên CUSTOMER).
     * Chặn tự gỡ quyền ADMIN hoặc chỉnh sửa quyền trên tài khoản ADMIN.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public AccountView revokeMerchant(UUID userId) {
        var actor = identityContext.requireCurrentActor();
        var user = accounts.findById(userId)
                .orElseThrow(IdentityException::accountNotFound);
        if (actor.userId().equals(user.getId()) && user.getRoles().contains(UserRole.ADMIN)) {
            throw new IllegalStateException("Cannot modify your own ADMIN account roles");
        }
        if (user.getRoles().contains(UserRole.ADMIN)) {
            throw new IllegalStateException("Cannot revoke roles from an ADMIN account");
        }
        user.revokeRole(UserRole.MERCHANT);
        return AccountView.from(accounts.save(user));
    }

    /**
     * Khóa/mở khóa tài khoản (ACTIVE <-> SUSPENDED).
     * Chặn tự khóa tài khoản đang đăng nhập và chặn khóa tài khoản ADMIN.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public AccountView updateStatus(UUID userId, AccountStatus targetStatus) {
        if (targetStatus != AccountStatus.ACTIVE && targetStatus != AccountStatus.SUSPENDED) {
            throw new IllegalArgumentException("Status must be ACTIVE or SUSPENDED");
        }
        var actor = identityContext.requireCurrentActor();
        var user = accounts.findById(userId)
                .orElseThrow(IdentityException::accountNotFound);
        if (targetStatus == AccountStatus.SUSPENDED) {
            if (actor.userId().equals(user.getId())) {
                throw new IllegalStateException("Cannot suspend your own account");
            }
            if (user.getRoles().contains(UserRole.ADMIN)) {
                throw new IllegalStateException("Cannot suspend an ADMIN account");
            }
            user.suspend();
        } else {
            user.activate();
        }
        return AccountView.from(accounts.save(user));
    }

    /**
     * RBAC đặt ở service, không chỉ ở controller.
     * Nếu sau này service được gọi từ GraphQL/batch/internal adapter thì rule ADMIN vẫn còn hiệu lực.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AccountPage listAccounts(int requestedPage, int requestedSize) {
        return listAccounts(requestedPage, requestedSize, null, null, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AccountPage listAccounts(
            int requestedPage,
            int requestedSize,
            String emailQuery,
            UserRole role,
            AccountStatus status
    ) {
        var page = Math.max(requestedPage, 0);
        var size = Math.min(Math.max(requestedSize, 1), 100);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<UserAccount> spec = (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            if (emailQuery != null && !emailQuery.isBlank()) {
                var pattern = "%" + emailQuery.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("email")), pattern));
            }
            if (role != null) {
                predicates.add(cb.isMember(role, root.get("roles")));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        var result = accounts.findAll(spec, pageable);
        return new AccountPage(
                result.getContent().stream().map(AccountView::from).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }
}
