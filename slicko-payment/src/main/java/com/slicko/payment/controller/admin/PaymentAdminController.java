package com.slicko.payment.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;
import com.slicko.payment.dto.PaymentRequests;
import com.slicko.payment.service.PaymentManagementService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class PaymentAdminController {
    private final PaymentManagementService service;

    public PaymentAdminController(PaymentManagementService service) {
        this.service = service;
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('order.read.all')")
    public ApiResponse<?> payments(
        @RequestParam(required = false) String status,
        @RequestParam(required = false) UUID orderId,
        @RequestParam(required = false) String gatewayPaymentId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "25") int size
    ) {
        return ApiResponse.of(service.adminPayments(status, orderId, gatewayPaymentId, page, size));
    }

    @GetMapping("/refunds")
    @PreAuthorize("hasAuthority('refund.approve')")
    public ApiResponse<?> refunds(
        @RequestParam(required = false) String status,
        @RequestParam(required = false) UUID orderId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "25") int size
    ) {
        return ApiResponse.of(service.adminRefunds(status, orderId, page, size));
    }

    @PostMapping("/payments/{paymentId}/refunds")
    @PreAuthorize("hasAuthority('refund.approve')")
    public ResponseEntity<ApiResponse<?>> createRefund(
        @PathVariable UUID paymentId,
        @Valid @RequestBody PaymentRequests.Refund request,
        @RequestHeader(value = "Idempotency-Key", required = false) String key,
        @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(
            service.refund(paymentId, request, key, subject(jwt))));
    }

    private UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Authenticated subject must be a UUID");
        }
    }
}
