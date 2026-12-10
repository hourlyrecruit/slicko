package com.slicko.commission.exception;

import com.slicko.common.error.ApiError;
import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.List;

/** Cases the shared handler would otherwise report as 500. Everything else stays with the shared handler. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CommissionExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> integrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        return build(ErrorCode.CONFLICT, "The change conflicts with existing data", req);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ApiError> stale(OptimisticLockingFailureException ex, HttpServletRequest req) {
        return build(ErrorCode.VERSION_CONFLICT, "Changed by someone else; reload and retry", req);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ApiError> badParameter(Exception ex, HttpServletRequest req) {
        return build(ErrorCode.VALIDATION_FAILED, "Missing or invalid request parameter", req);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> noRoute(NoResourceFoundException ex, HttpServletRequest req) {
        return build(ErrorCode.NOT_FOUND, "No such endpoint", req);
    }

    private ResponseEntity<ApiError> build(ErrorCode code, String message, HttpServletRequest req) {
        return ResponseEntity.status(code.status()).body(new ApiError(Instant.now(), code.status().value(),
            code.name(), message, req.getRequestURI(), MDC.get(CorrelationIdFilter.MDC_KEY), List.of()));
    }
}
