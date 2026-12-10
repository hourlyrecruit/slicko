
package com.slicko.inventory.exception;

import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class InventoryGlobalExceptionHandler {

    private ResponseEntity<Map<String, Object>> buildErrorResponse(
        HttpStatus status,
        String message,
        String errorCode) {

        Map<String, Object> response = new LinkedHashMap<>();

        response.put("timestamp", LocalDateTime.now());
        response.put("status", status.value());
        response.put("error", status.getReasonPhrase());
        response.put("errorCode", errorCode);
        response.put("message", message);

        return ResponseEntity.status(status).body(response);
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<Map<String, Object>> handleInsufficientStock(
        InsufficientStockException exception) {

        return buildErrorResponse(
            HttpStatus.CONFLICT,
            exception.getMessage(),
            "INSUFFICIENT_STOCK"
        );
    }

    @ExceptionHandler(StockNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleStockNotFound(
        StockNotFoundException exception) {

        return buildErrorResponse(
            HttpStatus.NOT_FOUND,
            exception.getMessage(),
            "STOCK_NOT_FOUND"
        );
    }

    @ExceptionHandler(ReservationNotActiveException.class)
    public ResponseEntity<Map<String, Object>> handleReservationNotActive(
        ReservationNotActiveException exception) {

        return buildErrorResponse(
            HttpStatus.CONFLICT,
            exception.getMessage(),
            "RESERVATION_NOT_ACTIVE"
        );
    }

    @ExceptionHandler(DuplicateStockException.class)
    public ResponseEntity<Map<String, Object>> handleDuplicateStock(
        DuplicateStockException exception) {

        return buildErrorResponse(
            HttpStatus.CONFLICT,
            exception.getMessage(),
            "DUPLICATE_STOCK"
        );
    }

    @ExceptionHandler(SellerNotEligibleException.class)
    public ResponseEntity<Map<String, Object>> handleSellerNotEligible(
        SellerNotEligibleException exception) {

        return buildErrorResponse(
            HttpStatus.FORBIDDEN,
            exception.getMessage(),
            "SELLER_NOT_ELIGIBLE"
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationErrors(
        MethodArgumentNotValidException exception) {

        Map<String, String> validationErrors = new LinkedHashMap<>();

        exception.getBindingResult()
            .getFieldErrors()
            .forEach(error -> validationErrors.putIfAbsent(
                error.getField(),
                error.getDefaultMessage()
            ));

        Map<String, Object> response = new LinkedHashMap<>();

        response.put("timestamp", LocalDateTime.now());
        response.put("status", HttpStatus.BAD_REQUEST.value());
        response.put("error", HttpStatus.BAD_REQUEST.getReasonPhrase());
        response.put("errorCode", "VALIDATION_FAILED");
        response.put("message", "Request validation failed");
        response.put("validationErrors", validationErrors);

        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraintViolation(
        ConstraintViolationException exception) {

        return buildErrorResponse(
            HttpStatus.BAD_REQUEST,
            exception.getMessage(),
            "CONSTRAINT_VIOLATION"
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidRequestBody(
        HttpMessageNotReadableException exception) {

        return buildErrorResponse(
            HttpStatus.BAD_REQUEST,
            "Invalid request body or unsupported enum value",
            "INVALID_REQUEST_BODY"
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(
        MethodArgumentTypeMismatchException exception) {

        return buildErrorResponse(
            HttpStatus.BAD_REQUEST,
            "Invalid value for parameter: " + exception.getName(),
            "INVALID_PARAMETER"
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrityViolation(
        DataIntegrityViolationException exception) {

        return buildErrorResponse(
            HttpStatus.CONFLICT,
            "Database constraint violation. Check the submitted data.",
            "DATA_INTEGRITY_VIOLATION"
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneralException(
        Exception exception) {

        return buildErrorResponse(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "An unexpected error occurred",
            "INTERNAL_SERVER_ERROR"
        );
    }
}
