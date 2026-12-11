package com.slicko.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(SlickoException.class)
    ResponseEntity<ApiError> slicko(SlickoException ex, HttpServletRequest req) {
        return build(ex.code(), ex.getMessage(), req, ex.issues());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<ApiError.FieldIssue> issues = ex.getBindingResult().getFieldErrors().stream()
                .map(f -> new ApiError.FieldIssue(f.getField(), f.getDefaultMessage())).toList();
        return build(ErrorCode.VALIDATION_FAILED, "Request validation failed", req, issues);
    }

    @ExceptionHandler({ConstraintViolationException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ApiError> badInput(Exception ex, HttpServletRequest req) {
        return build(ErrorCode.VALIDATION_FAILED, "Request validation failed", req, List.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> denied(AccessDeniedException ex, HttpServletRequest req) {
        return build(ErrorCode.FORBIDDEN, "Access denied", req, List.of());
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    ResponseEntity<ApiError> notFound(Exception ex, HttpServletRequest req) {
        String msg = (ex.getMessage() == null || ex.getMessage().isBlank()) ? "Resource not found" : ex.getMessage();
        return build(ErrorCode.NOT_FOUND, msg, req, List.of());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> badArg(IllegalArgumentException ex, HttpServletRequest req) {
        String msg = (ex.getMessage() == null || ex.getMessage().isBlank()) ? "Invalid argument" : ex.getMessage();
        return build(ErrorCode.VALIDATION_FAILED, msg, req, List.of());
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ApiError> badParam(Exception ex, HttpServletRequest req) {
        return build(ErrorCode.VALIDATION_FAILED, "Invalid request parameter", req, List.of());
    }

    @ExceptionHandler(org.springframework.web.bind.MissingRequestHeaderException.class)
    ResponseEntity<ApiError> missingHeader(org.springframework.web.bind.MissingRequestHeaderException ex, HttpServletRequest req) {
        String message = "Required header is missing: " + ex.getHeaderName();
        return build(ErrorCode.VALIDATION_FAILED, message, req, List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> methodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest req) {
        return build(ErrorCode.VALIDATION_FAILED, "HTTP method not supported", req, List.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception ex, HttpServletRequest req) {
        log.error("Unexpected error", ex);   // details stay in logs, never in the response
        return build(ErrorCode.INTERNAL_ERROR, "Unexpected error", req, List.of());
    }

    private ResponseEntity<ApiError> build(ErrorCode code, String msg, HttpServletRequest req, List<ApiError.FieldIssue> issues) {
        ApiError body = new ApiError(Instant.now(), code.status().value(), code.name(), msg,
                req.getRequestURI(), MDC.get(CorrelationIdFilter.MDC_KEY), issues);
        return ResponseEntity.status(code.status()).body(body);
    }
}
