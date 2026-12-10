package com.slicko.shipping.exception;

import com.slicko.common.error.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps the shipping-specific error codes to the standard error body (api-contracts: timestamp, status, code, message,
 * path, correlationId, fieldErrors). Runs before slicko-common's catch-all handler.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ShippingExceptionHandler {
    @ExceptionHandler(ShippingException.class)
    ResponseEntity<ApiError> shipping(ShippingException ex, HttpServletRequest req) {
        return build(ex.code(), ex.getMessage(), req);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiError> lock(ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
        return build(ShippingErrorCode.VERSION_CONFLICT, "The shipment was modified concurrently; retry", req);
    }

    private ResponseEntity<ApiError> build(ShippingErrorCode code, String msg, HttpServletRequest req) {
        ApiError body = new ApiError(Instant.now(), code.status().value(), code.name(), msg,
                req.getRequestURI(), MDC.get("correlationId"), List.of());
        return ResponseEntity.status(code.status()).body(body);
    }
}
