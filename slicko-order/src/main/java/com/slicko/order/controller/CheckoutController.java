package com.slicko.order.controller;

import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.service.CheckoutService;
import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.CheckoutResponse;
import com.slicko.common.error.ErrorCode;
import com.slicko.order.exception.OrderServiceException;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkoutService;

    @PostMapping("/checkout")
    public ResponseEntity<ApiResponse<CheckoutResponse>> checkout(
        @Valid @RequestBody CheckoutRequest request,
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId;
        try {
            customerId = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new OrderServiceException(
                ErrorCode.UNAUTHENTICATED,
                "Authenticated user subject must be a UUID"
            );
        }
        String email = jwt.getClaimAsString("email");
        ApiResponse<CheckoutResponse> response =
            checkoutService.checkout(request, idempotencyKey, customerId, email);

        return ResponseEntity.status(201).body(response);
    }
}
