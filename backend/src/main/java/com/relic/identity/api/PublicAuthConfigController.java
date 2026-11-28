package com.relic.identity.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
class PublicAuthConfigController {
    // OAuth Client ID là dữ liệu công khai; không trả JWT secret hay thông tin Merchant.
    private final String clientId;
    PublicAuthConfigController(@Value("${relic.identity.google.client-id:}") String clientId) { this.clientId = clientId; }
    @GetMapping("/config")
    ResponseEntity<Map<String,String>> config() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("googleClientId", clientId));
    }
}
