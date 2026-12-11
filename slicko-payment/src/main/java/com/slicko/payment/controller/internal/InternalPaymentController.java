package com.slicko.payment.controller.internal;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;
import com.slicko.payment.dto.PaymentRequests;
import com.slicko.payment.service.PaymentManagementService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/**
 * Internal payment endpoints. The shared
 * {@code InternalServiceAuthenticationFilter} (slicko-common) already proved
 * the service token and an allowlisted caller before this controller runs.
 * This class only adds the narrower per-endpoint caller rule: create and
 * refund are order-service only; reads also allow commission-service.
 */
@RestController
@RequestMapping("/internal/v1/payments")
public class InternalPaymentController {
    private final PaymentManagementService service;

    public InternalPaymentController(PaymentManagementService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<?>> create(
        @Valid @RequestBody PaymentRequests.Create request,
        @RequestHeader(value = "Idempotency-Key", required = false) String key,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @AuthenticationPrincipal Jwt jwt
    ) {
        requireCaller(caller, "slicko-order");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(
            service.create(request, subject(jwt), key)));
    }

    @GetMapping("/{paymentId}")
    public ApiResponse<?> get(
        @PathVariable UUID paymentId,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller
    ) {
        requireCaller(caller, "slicko-order", "slicko-commission");
        return ApiResponse.of(service.getInternal(paymentId));
    }

    @GetMapping("/by-order/{orderId}")
    public ApiResponse<?> byOrder(
        @PathVariable UUID orderId,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller
    ) {
        requireCaller(caller, "slicko-order", "slicko-commission");
        return ApiResponse.of(service.getByOrder(orderId));
    }

    @PostMapping("/{paymentId}/refunds")
    public ResponseEntity<ApiResponse<?>> refund(
        @PathVariable UUID paymentId,
        @Valid @RequestBody PaymentRequests.Refund request,
        @RequestHeader(value = "Idempotency-Key", required = false) String key,
        @RequestHeader(value = "X-Caller-Service", required = false) String caller,
        @AuthenticationPrincipal Jwt jwt
    ) {
        requireCaller(caller, "slicko-order");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(
            service.refund(paymentId, request, key, optionalSubject(jwt))));
    }

    private void requireCaller(String caller, String... allowed) {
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
