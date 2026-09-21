package com.relic.identity.application;

import com.relic.identity.application.IdentityModels.AccountPage;
import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.infrastructure.UserAccountRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityAdminService {

    private final UserAccountRepository accounts;

    public IdentityAdminService(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    /**
     * RBAC đặt ở service, không chỉ ở controller.
     * Nếu sau này service được gọi từ GraphQL/batch/internal adapter thì rule ADMIN vẫn còn hiệu lực.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AccountPage listAccounts(int requestedPage, int requestedSize) {
        var page = Math.max(requestedPage, 0);
        var size = Math.min(Math.max(requestedSize, 1), 100);
        var result = accounts.findAll(PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt")
        ));

        return new AccountPage(
                result.getContent().stream().map(AccountView::from).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }
}
