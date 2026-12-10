package com.slicko.auth.controller;

import com.slicko.auth.dto.request.ChangePasswordRequest;
import com.slicko.auth.dto.request.ForgotPasswordRequest;
import com.slicko.auth.dto.request.ResetPasswordRequest;
import com.slicko.auth.service.PasswordService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Password", description = "Forgot, reset and change password.")
@RestController
@RequestMapping("/api/v1/auth")
public class PasswordController {
    private final PasswordService passwordService;

    public PasswordController(PasswordService passwordService) {
        this.passwordService = passwordService;
    }

    @Operation(summary = "Forgot password", description = "Public. Sends a reset link if the email exists; always returns 202.")
    @SecurityRequirements
    @PostMapping("/password/forgot")
    public ResponseEntity<Void> forgot(@RequestBody ForgotPasswordRequest req) {
        passwordService.forgot(req);
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @Operation(summary = "Reset password", description = "Public. Consumes a reset token and sets a new password.")
    @SecurityRequirements
    @PostMapping("/password/reset")
    public ResponseEntity<Void> reset(@RequestBody ResetPasswordRequest req) {
        passwordService.reset(req);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Change password", description = "Authenticated. Changes the password for the current user.")
    @PostMapping("/password/change")
    public ResponseEntity<Void> change(Authentication auth, @RequestBody ChangePasswordRequest req) {
        passwordService.change(UUID.fromString(auth.getName()), req);
        return ResponseEntity.noContent().build();
    }
}