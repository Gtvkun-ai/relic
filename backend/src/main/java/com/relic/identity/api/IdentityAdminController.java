package com.relic.identity.api;

import com.relic.identity.application.IdentityAdminService;
import com.relic.identity.application.IdentityModels.AccountPage;
import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.domain.AccountStatus;
import com.relic.identity.domain.UserRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/identity")
@PreAuthorize("hasRole('ADMIN')")
public class IdentityAdminController {

    private final IdentityAdminService adminService;

    public IdentityAdminController(IdentityAdminService adminService) {
        this.adminService = adminService;
    }

    public record UpdateStatusRequest(@NotNull AccountStatus status) {}

    @PostMapping("/users/{userId}/merchant")
    public AccountView grantMerchant(@PathVariable UUID userId) {
        return adminService.grantMerchant(userId);
    }

    @DeleteMapping("/users/{userId}/merchant")
    public AccountView revokeMerchant(@PathVariable UUID userId) {
        return adminService.revokeMerchant(userId);
    }

    @PostMapping("/users/{userId}/status")
    public AccountView updateStatus(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateStatusRequest body
    ) {
        return adminService.updateStatus(userId, body.status());
    }

    @GetMapping("/users")
    public AccountPage users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) AccountStatus status
    ) {
        return adminService.listAccounts(page, size, email, role, status);
    }
}
