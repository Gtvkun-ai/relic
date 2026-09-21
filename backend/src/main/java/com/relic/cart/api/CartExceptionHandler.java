package com.relic.cart.api;

import com.relic.cart.application.CartException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = CartController.class)
public class CartExceptionHandler {

    @ExceptionHandler(CartException.class)
    ResponseEntity<ApiError> cartError(CartException exception) {
        var status = switch (exception.getReason()) {
            case PRODUCT_UNAVAILABLE, ITEM_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONCURRENT_MODIFICATION -> HttpStatus.CONFLICT;
            case INVALID_QUANTITY -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status)
                .body(ApiError.of(status, "CART_" + exception.getReason().name(), exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> validationError(MethodArgumentNotValidException exception) {
        return ResponseEntity.badRequest()
                .body(ApiError.of(HttpStatus.BAD_REQUEST, "CART_INVALID_REQUEST", "Cart request is invalid"));
    }

    record ApiError(Instant timestamp, int status, String code, String message) {
        static ApiError of(HttpStatus status, String code, String message) {
            return new ApiError(Instant.now(), status.value(), code, message);
        }
    }
}
