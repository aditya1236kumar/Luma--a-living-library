package com.luma.common;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = switch (status.value()) {
            case 400 -> "Check the request fields and try again.";
            case 404 -> "The requested resource was not found.";
            case 405 -> "This HTTP method is not supported for the resource.";
            case 413 -> "The file exceeds the upload limit.";
            case 415 -> "The request content type is not supported.";
            default -> status.is5xxServerError() ? "The service could not complete the request."
                    : "The request could not be processed.";
        };
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        var knownStatus = HttpStatus.resolve(status.value());
        problem.setProperty("code", knownStatus == null ? "REQUEST_FAILED" : knownStatus.name());
        var traceId = UUID.randomUUID().toString();
        problem.setProperty("traceId", traceId);
        if (status.is5xxServerError()) {
            LOG.atError().addKeyValue("traceId", traceId)
                    .addKeyValue("errorType", ex.getClass().getName()).log("Request failed");
        }
        return super.handleExceptionInternal(ex, problem, headers, status, request);
    }

    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,
            org.springframework.dao.DataIntegrityViolationException.class})
    public ResponseEntity<Object> conflict(Exception ex, WebRequest request) {
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.CONFLICT, request);
    }

    @ExceptionHandler({org.springframework.dao.QueryTimeoutException.class,
            org.springframework.jdbc.CannotGetJdbcConnectionException.class,
            org.springframework.transaction.CannotCreateTransactionException.class})
    public ResponseEntity<Object> temporarilyUnavailable(Exception ex, WebRequest request) {
        var headers = new HttpHeaders();
        headers.set("Retry-After","3");
        return handleExceptionInternal(ex, null, headers, HttpStatus.SERVICE_UNAVAILABLE, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> unexpected(Exception ex, WebRequest request) {
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }
}
