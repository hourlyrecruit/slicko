package com.slicko.payment.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;
import com.slicko.payment.dto.PaymentRequests;
import com.slicko.payment.service.PaymentManagementService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    private final PaymentManagementService service;

    public PaymentController(PaymentManagementService service) {
        this.service = service;
    }

    @GetMapping("/{paymentId}")
    public ApiResponse<?> get(@PathVariable UUID paymentId, @AuthenticationPrincipal Jwt jwt) {
        if (jwt.getClaimAsStringList("roles") != null
            && jwt.getClaimAsStringList("roles").contains("ADMIN")) {
            return ApiResponse.of(service.getInternal(paymentId));
        }
        return ApiResponse.of(service.get(paymentId, subject(jwt)));
    }

    @PostMapping("/{paymentId}/verify")
    public ApiResponse<?> verify(
        @PathVariable UUID paymentId,
        @Valid @RequestBody PaymentRequests.Verify request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        return ApiResponse.of(service.verify(paymentId, subject(jwt), request));
    }

    private UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Authenticated subject must be a UUID");
        }
    }
}
