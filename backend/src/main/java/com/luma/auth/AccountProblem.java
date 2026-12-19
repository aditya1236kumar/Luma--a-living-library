package com.luma.auth;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.json.JsonMapper;

public final class AccountProblem extends RuntimeException {
    private final HttpStatus status;

    public AccountProblem(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    static AccountProblem invalidLink() {
        return new AccountProblem(HttpStatus.BAD_REQUEST, "This link is invalid or expired. Request a new one.");
    }

    static AccountProblem unavailable() {
        return new AccountProblem(HttpStatus.CONFLICT, "This account cannot be created. Try signing in.");
    }

    static void write(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(JSON.writeValueAsString(Map.of("title", status.getReasonPhrase(),
                "status", status.value(), "detail", message, "code", status.name(), "traceId", UUID.randomUUID())));
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @RestControllerAdvice
    @org.springframework.core.annotation.Order(0)
    static class Handler {
        @ExceptionHandler(AccountProblem.class)
        ProblemDetail handle(AccountProblem error) {
            var problem = ProblemDetail.forStatusAndDetail(error.status, error.getMessage());
            problem.setProperty("code", error.status.name());
            problem.setProperty("traceId", UUID.randomUUID().toString());
            return problem;
        }
    }
}
