package com.relic.identity.api;

import com.relic.identity.application.IdentityAdminService;
import com.relic.identity.application.IdentityModels.AccountPage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/identity")
public class IdentityAdminController {

    private final IdentityAdminService adminService;

    public IdentityAdminController(IdentityAdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/users/{userId}/merchant")
    public com.relic.identity.application.IdentityModels.AccountView grantMerchant(@PathVariable UUID userId) {
        return adminService.grantMerchant(userId);
    }

    @GetMapping("/users")
    public AccountPage users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return adminService.listAccounts(page, size);
    }
}
