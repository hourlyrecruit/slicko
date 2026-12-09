package com.slicko.auth.controller;

import com.slicko.auth.dto.request.ChangePasswordRequest;
import com.slicko.auth.dto.request.ForgotPasswordRequest;
import com.slicko.auth.dto.request.ResetPasswordRequest;
import com.slicko.auth.service.PasswordService;
import com.slicko.common.error.ApiResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class PasswordController {
    private final PasswordService passwordService;

    public PasswordController(PasswordService passwordService) {
        this.passwordService = passwordService;
    }

    @PostMapping("/password/forgot")
    public ResponseEntity<Void> forgot(@RequestBody ForgotPasswordRequest req) {
        passwordService.forgot(req);
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @PostMapping("/password/reset")
    public ResponseEntity<Void> reset(@RequestBody ResetPasswordRequest req) {
        passwordService.reset(req);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password/change")
    public ResponseEntity<Void> change(Authentication auth, @RequestBody ChangePasswordRequest req) {
        passwordService.change(UUID.fromString(auth.getName()), req);
        return ResponseEntity.noContent().build();
    }
}