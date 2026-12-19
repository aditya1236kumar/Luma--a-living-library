package com.luma.books.discovery;

import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

public final class CatalogFailure extends RuntimeException {
    final HttpStatus status;

    CatalogFailure(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    static CatalogFailure input(String message) {
        return new CatalogFailure(HttpStatus.BAD_REQUEST, message);
    }

    static CatalogFailure malformed() {
        return new CatalogFailure(HttpStatus.BAD_GATEWAY, "Open Library returned incomplete or invalid data.");
    }

    static CatalogFailure busy() {
        return new CatalogFailure(HttpStatus.SERVICE_UNAVAILABLE, "Open Library is busy. Try again later.");
    }

    static CatalogFailure missing() {
        return new CatalogFailure(HttpStatus.NOT_FOUND, "This work was not found in Open Library.");
    }

    @Order(-1)
    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(CatalogFailure.class)
        ProblemDetail problem(CatalogFailure error) {
            var body = ProblemDetail.forStatusAndDetail(error.status, error.getMessage());
            body.setProperty("code", "CATALOG_" + error.status.name());
            body.setProperty("traceId", UUID.randomUUID().toString());
            return body;
        }
    }
}
