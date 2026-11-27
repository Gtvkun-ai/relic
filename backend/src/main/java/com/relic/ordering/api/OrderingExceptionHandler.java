package com.relic.ordering.api;

import com.relic.ordering.application.OrderingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = OrderingController.class)
public class OrderingExceptionHandler {

    @ExceptionHandler(OrderingException.class)
    ResponseEntity<ApiError> orderingError(OrderingException exception) {
        var status = switch (exception.getReason()) {
            case EMPTY_CART, MULTIPLE_CURRENCIES -> HttpStatus.BAD_REQUEST;
            case PRODUCT_UNAVAILABLE, ORDER_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case DROP_CLOSED, DROP_ACCOUNT_LIMIT, DROP_EDITION_LIMIT, PRICE_CHANGED, STOCK_UNAVAILABLE, INSUFFICIENT_STOCK,
                    INVALID_STATE, CONCURRENT_MODIFICATION -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status)
                .body(ApiError.of(status, "ORDER_" + exception.getReason().name(), exception.getMessage()));
    }

    record ApiError(Instant timestamp, int status, String code, String message) {
        static ApiError of(HttpStatus status, String code, String message) {
            return new ApiError(Instant.now(), status.value(), code, message);
        }
    }
}
