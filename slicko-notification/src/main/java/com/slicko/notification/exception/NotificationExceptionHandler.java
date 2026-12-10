package com.slicko.notification.exception;

import com.slicko.common.error.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps notification-specific codes to the standard error body; runs before slicko-common's catch-all handler. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class NotificationExceptionHandler {
    @ExceptionHandler(NotificationException.class)
    ResponseEntity<ApiError> handle(NotificationException ex, HttpServletRequest req) {
        ApiError body = new ApiError(Instant.now(), ex.code().status().value(), ex.code().name(), ex.getMessage(),
                req.getRequestURI(), MDC.get("correlationId"), List.of());
        return ResponseEntity.status(ex.code().status()).body(body);
    }
}
