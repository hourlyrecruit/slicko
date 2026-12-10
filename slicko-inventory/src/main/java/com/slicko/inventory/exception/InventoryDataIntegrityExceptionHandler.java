package com.slicko.inventory.exception;

import com.slicko.common.error.ApiError;
import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class InventoryDataIntegrityExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> conflict(DataIntegrityViolationException ex, HttpServletRequest req) {
        ApiError body = new ApiError(
            Instant.now(),
            ErrorCode.CONFLICT.status().value(),
            ErrorCode.CONFLICT.name(),
            "The request conflicts with existing data",
            req.getRequestURI(),
            MDC.get(CorrelationIdFilter.MDC_KEY),
            List.of()
        );
        return ResponseEntity.status(ErrorCode.CONFLICT.status()).body(body);
    }
}
