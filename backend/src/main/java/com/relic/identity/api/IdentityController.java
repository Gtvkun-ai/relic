package com.relic.identity.api;

import com.relic.identity.IdentityContext;
import com.relic.identity.application.IdentityAuthenticationService;
import com.relic.identity.application.GoogleAuthenticationService;
import com.relic.identity.application.IdentityModels.AccountView;
import com.relic.identity.application.IdentityModels.AuthResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class IdentityController {

    private final IdentityAuthenticationService authenticationService;
    private final IdentityContext identityContext;
    private final GoogleAuthenticationService googleAuth;

    public IdentityController(
            IdentityAuthenticationService authenticationService,
            IdentityContext identityContext,
            GoogleAuthenticationService googleAuth
    ) {
        this.authenticationService = authenticationService;
        this.identityContext = identityContext;
        this.googleAuth = googleAuth;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResult> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authenticationService.register(request.email(), request.password()));
    }

    @PostMapping("/login")
    public AuthResult login(@Valid @RequestBody LoginRequest request) {
        return authenticationService.login(request.email(), request.password());
    }

    /** Google Identity Services ID token -> internal RELIC JWT. */
    @PostMapping("/google")
    public AuthResult google(@Valid @RequestBody GoogleLoginRequest request) {
        return googleAuth.signIn(request.idToken());
    }

    /** Requires the user to be logged in with a RELIC Bearer JWT first. */
    @PostMapping("/google/link")
    public AccountView linkGoogle(@Valid @RequestBody GoogleLoginRequest request) {
        return googleAuth.link(request.idToken());
    }

    @GetMapping("/me")
    public AccountView me() {
        var actor = identityContext.requireCurrentActor();
        // Query DB để /me phản ánh account state hiện tại, thay vì chỉ echo claim trong token.
        return authenticationService.account(actor.userId());
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(min = 8, max = 72) String password
    ) {
    }

    public record GoogleLoginRequest(
            @NotBlank String idToken
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(min = 8, max = 72) String password
    ) {
    }
}
