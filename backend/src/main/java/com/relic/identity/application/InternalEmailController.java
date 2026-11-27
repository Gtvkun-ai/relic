package com.relic.identity.application;

import com.relic.config.InternalServiceClient;
import com.relic.identity.IdentityEmailDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

/** Chỉ Notification được tra email đang active; không mở bảng user hoặc JWT secret cho worker. */
@RestController
@Profile("microservices")
@RequestMapping("/internal/v1/notification")
public class InternalEmailController {
    private final IdentityEmailDirectory directory;
    private final String token;
    public InternalEmailController(IdentityEmailDirectory directory,@Value("${relic.services.notification-token}") String token) {
        InternalServiceClient.requireToken(token); this.directory=directory; this.token=token;
    }
    public record Address(String email) {}
    @GetMapping("/email/{id}")
    public Address email(@PathVariable UUID id,@RequestHeader(value=InternalServiceClient.HEADER,required=false) String supplied) {
        if (!InternalServiceClient.matches(token,supplied)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return new Address(directory.activeEmail(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }
}
