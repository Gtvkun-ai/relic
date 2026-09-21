package com.relic.catalog.api;

import com.relic.catalog.application.CatalogProductNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = CatalogController.class)
public class CatalogExceptionHandler {

    @ExceptionHandler(CatalogProductNotFoundException.class)
    ResponseEntity<ApiError> handleNotFound(CatalogProductNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiError.of(404, "CATALOG_PRODUCT_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class})
    ResponseEntity<ApiError> handleBadRequest(Exception exception) {
        return ResponseEntity.badRequest()
                .body(ApiError.of(400, "CATALOG_BAD_REQUEST", exception.getMessage()));
    }

    record ApiError(Instant timestamp, int status, String code, String message) {
        static ApiError of(int status, String code, String message) {
            return new ApiError(Instant.now(), status, code, message);
        }
    }
}
