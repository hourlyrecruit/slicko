package com.slicko.order.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class OrderGlobalExceptionHandler {

    private static final Logger log =
        LoggerFactory.getLogger(OrderGlobalExceptionHandler.class);

    private ApiErrorResponse createResponse(
        ErrorCode errorCode,
        String message,
        List<String> details,
        HttpStatus status,
        HttpServletRequest request
    ) {
        String correlationId =
            request.getHeader("X-Correlation-ID");

        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        ApiErrorResponse response = new ApiErrorResponse(
            new ApiErrorResponse.ErrorDetail(
                errorCode.name(),
                message,
                details
            ),
            new ApiErrorResponse.Meta(
                correlationId,
                Instant.now()
            )
        );

        return response;
    }

    @ExceptionHandler(OrderServiceException.class)
    public ResponseEntity<ApiErrorResponse> handleOrderServiceException(
        OrderServiceException exception,
        HttpServletRequest request
    ) {
        ApiErrorResponse response = createResponse(
            exception.getErrorCode(),
            exception.getMessage(),
            List.of(),
            exception.getHttpStatus(),
            request
        );

        return ResponseEntity
            .status(exception.getHttpStatus())
            .body(response);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationException(
        MethodArgumentNotValidException exception,
        HttpServletRequest request
    ) {
        List<String> details = exception.getBindingResult()
            .getFieldErrors()
            .stream()
            .map(this::formatFieldError)
            .toList();

        ApiErrorResponse response = createResponse(
            ErrorCode.VALIDATION_ERROR,
            "Request validation failed",
            details,
            HttpStatus.BAD_REQUEST,
            request
        );

        return ResponseEntity
            .badRequest()
            .body(response);
    }

    private String formatFieldError(FieldError error) {
        return error.getField() + ": " + error.getDefaultMessage();
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
        ConstraintViolationException exception,
        HttpServletRequest request
    ) {
        List<String> details = exception.getConstraintViolations()
            .stream()
            .map(violation ->
                violation.getPropertyPath()
                    + ": "
                    + violation.getMessage()
            )
            .toList();

        ApiErrorResponse response = createResponse(
            ErrorCode.VALIDATION_ERROR,
            "Request validation failed",
            details,
            HttpStatus.BAD_REQUEST,
            request
        );

        return ResponseEntity
            .badRequest()
            .body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRequestBody(
        HttpMessageNotReadableException exception,
        HttpServletRequest request
    ) {
        ApiErrorResponse response = createResponse(
            ErrorCode.BAD_REQUEST,
            "Request body is missing or contains invalid data",
            List.of(),
            HttpStatus.BAD_REQUEST,
            request
        );

        return ResponseEntity
            .badRequest()
            .body(response);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthenticationException(
        AuthenticationException exception,
        HttpServletRequest request
    ) {
        ApiErrorResponse response = createResponse(
            ErrorCode.UNAUTHORIZED,
            "Authentication is required",
            List.of(),
            HttpStatus.UNAUTHORIZED,
            request
        );

        return ResponseEntity
            .status(HttpStatus.UNAUTHORIZED)
            .body(response);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDeniedException(
        AccessDeniedException exception,
        HttpServletRequest request
    ) {
        ApiErrorResponse response = createResponse(
            ErrorCode.FORBIDDEN,
            "You do not have permission to perform this action",
            List.of(),
            HttpStatus.FORBIDDEN,
            request
        );

        return ResponseEntity
            .status(HttpStatus.FORBIDDEN)
            .body(response);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
        DataIntegrityViolationException exception,
        HttpServletRequest request
    ) {
        log.warn("Database constraint violation", exception);

        ApiErrorResponse response = createResponse(
            ErrorCode.CONFLICT,
            "The request conflicts with existing data",
            List.of(),
            HttpStatus.CONFLICT,
            request
        );

        return ResponseEntity
            .status(HttpStatus.CONFLICT)
            .body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
        Exception exception,
        HttpServletRequest request
    ) {
        log.error("Unexpected order-service exception", exception);

        ApiErrorResponse response = createResponse(
            ErrorCode.INTERNAL_SERVER_ERROR,
            "An unexpected error occurred",
            List.of(),
            HttpStatus.INTERNAL_SERVER_ERROR,
            request
        );

        return ResponseEntity
            .status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(response);
    }
}
