package com.slicko.auth.controller;

import com.slicko.auth.dto.request.VerifyEmailRequest;
import com.slicko.auth.service.VerificationService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Email verification", description = "Verify email and resend verification link.")
@RestController
@RequestMapping("/api/v1/auth")
public class VerificationController {
    private final VerificationService verificationService;

    public VerificationController(VerificationService verificationService) {
        this.verificationService = verificationService;
    }

    @Operation(summary = "Verify email", description = "Public. Consumes a verification token.")
    @SecurityRequirements
    @PostMapping("/verify/email")
    public ResponseEntity<ApiResponse<String>> verify(@RequestBody VerifyEmailRequest req) {
        verificationService.verify(req);
        return ResponseEntity.ok(ApiResponse.of("verified"));
    }

    @Operation(summary = "Resend verification", description = "Authenticated. Issues a new verification link for unverified users.")
    @PostMapping("/verify/email/resend")
    public ResponseEntity<Void> resend(Authentication auth) {
        verificationService.resend(UUID.fromString(auth.getName()));
        return ResponseEntity.noContent().build();
    }
}