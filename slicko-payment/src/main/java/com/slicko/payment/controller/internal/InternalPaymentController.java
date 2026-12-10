package com.slicko.payment.controller.internal;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;
import com.slicko.payment.dto.PaymentRequests;
import com.slicko.payment.service.PaymentManagementService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/payments")
public class InternalPaymentController {
    private final PaymentManagementService service;
    private final String internalToken;

    public InternalPaymentController(
        PaymentManagementService service,
        @Value("${PAYMENT_INTERNAL_TOKEN:}") String internalToken
    ) {
        this.service = service;
        this.internalToken = internalToken;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<?>> create(
        @Valid @RequestBody PaymentRequests.Create request,
        @RequestHeader(value = "Idempotency-Key", required = false) String key,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
        @AuthenticationPrincipal Jwt jwt
    ) {
        requireCaller(caller, token, "order-service");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(
            service.create(request, subject(jwt), key)));
    }

    @GetMapping("/{paymentId}")
    public ApiResponse<?> get(
        @PathVariable UUID paymentId,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @RequestHeader(value = "X-Internal-Service-Token", required = false) String token
    ) {
        requireCaller(caller, token, "order-service", "commission-service");
        return ApiResponse.of(service.getInternal(paymentId));
    }

    @GetMapping("/by-order/{orderId}")
    public ApiResponse<?> byOrder(
        @PathVariable UUID orderId,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @RequestHeader(value = "X-Internal-Service-Token", required = false) String token
    ) {
        requireCaller(caller, token, "order-service", "commission-service");
        return ApiResponse.of(service.getByOrder(orderId));
    }

    @PostMapping("/{paymentId}/refunds")
    public ResponseEntity<ApiResponse<?>> refund(
        @PathVariable UUID paymentId,
        @Valid @RequestBody PaymentRequests.Refund request,
        @RequestHeader(value = "Idempotency-Key", required = false) String key,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
        @AuthenticationPrincipal Jwt jwt
    ) {
        requireCaller(caller, token, "order-service");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(
            service.refund(paymentId, request, key, optionalSubject(jwt))));
    }

    private void requireCaller(String caller, String supplied, String... allowed) {
        if (internalToken.length() < 32 || supplied == null
            || !MessageDigest.isEqual(internalToken.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Internal service authentication failed");
        }
        if (caller == null) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Calling service is not authorized");
        }
        for (String service : allowed) if (service.equals(caller)) return;
        throw new SlickoException(ErrorCode.FORBIDDEN, "Calling service is not authorized");
    }

    private UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Authenticated subject must be a UUID");
        }
    }

    private UUID optionalSubject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
