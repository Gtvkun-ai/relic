package com.relic.identity.api;

import com.relic.identity.application.IdentityException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = {IdentityController.class, IdentityAdminController.class})
public class IdentityExceptionHandler {

    @ExceptionHandler(IdentityException.class)
    ResponseEntity<ApiError> identityError(IdentityException exception) {
        var status = switch (exception.getReason()) {
            case EMAIL_ALREADY_EXISTS -> HttpStatus.CONFLICT;
            case ACCOUNT_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case GOOGLE_EMAIL_ALREADY_REGISTERED, GOOGLE_ALREADY_LINKED -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(ApiError.of(status, exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiError.of(HttpStatus.BAD_REQUEST, exception.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ApiError> conflict(IllegalStateException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(HttpStatus.CONFLICT, exception.getMessage()));
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ApiError> badCredentials(BadCredentialsException exception) {
        var status = HttpStatus.UNAUTHORIZED;
        var message = "Invalid email or password".equals(exception.getMessage())
                ? "Invalid email or password"
                : "Google authentication failed";
        return ResponseEntity.status(status).body(ApiError.of(status, message));
    }

    public record ApiError(Instant timestamp, int status, String error, String message) {
        static ApiError of(HttpStatus status, String message) {
            return new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message);
        }
    }
}
