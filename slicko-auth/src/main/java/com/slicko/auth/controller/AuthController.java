package com.slicko.auth.controller;

import com.slicko.auth.dto.request.LoginRequest;
import com.slicko.auth.dto.request.LogoutRequest;
import com.slicko.auth.dto.request.RefreshRequest;
import com.slicko.auth.dto.request.RegisterRequest;
import com.slicko.auth.dto.response.MeResponse;
import com.slicko.auth.dto.response.TokenResponse;
import com.slicko.auth.entity.User;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.security.JwtService;
import com.slicko.auth.service.AuthenticationService;
import com.slicko.auth.service.IdentityQueryService;
import com.slicko.auth.service.RegistrationService;
import com.slicko.auth.service.TokenService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Authentication", description = "Registration, login, token refresh, logout and current user.")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final RegistrationService registrationService;
    private final AuthenticationService authenticationService;
    private final TokenService tokenService;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final IdentityQueryService identityQueryService;
    private final com.slicko.auth.infrastructure.client.SellerEligibilityClient sellerClient;

    public AuthController(RegistrationService registrationService, AuthenticationService authenticationService,
                          TokenService tokenService, UserRepository userRepository, JwtService jwtService,
                          IdentityQueryService identityQueryService,
                          com.slicko.auth.infrastructure.client.SellerEligibilityClient sellerClient) {
        this.registrationService = registrationService;
        this.authenticationService = authenticationService;
        this.tokenService = tokenService;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.identityQueryService = identityQueryService;
        this.sellerClient = sellerClient;
    }

    @Operation(summary = "Register", description = "Public. Creates a CUSTOMER account in PENDING status and returns a token pair.")
    @SecurityRequirements
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<TokenResponse>> register(@RequestBody RegisterRequest req,
                                                              @RequestHeader(value = "X-Forwarded-For", required = false) String ip,
                                                              @RequestHeader(value = "User-Agent", required = false) String ua) {
        TokenResponse res = registrationService.register(req, ip, ua);
        return ResponseEntity.status(201).body(ApiResponse.of(res));
    }

    @Operation(summary = "Login", description = "Public. Exchanges email and password for an access and refresh token.")
    @SecurityRequirements
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<TokenResponse>> login(@RequestBody LoginRequest req,
                                                           @RequestHeader(value = "X-Forwarded-For", required = false) String ip,
                                                           @RequestHeader(value = "User-Agent", required = false) String ua) {
        TokenResponse res = authenticationService.login(req, ip, ua);
        return ResponseEntity.ok(ApiResponse.of(res));
    }

    @Operation(summary = "Refresh token", description = "Public. Rotates the refresh token and returns a new token pair.")
    @SecurityRequirements
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(@RequestBody RefreshRequest req,
                                                              @RequestHeader(value = "X-Forwarded-For", required = false) String ip,
                                                              @RequestHeader(value = "User-Agent", required = false) String ua) {
        var rot = tokenService.rotateRefreshToken(req.refreshToken(), ip, ua);
        User user = userRepository.findById(rot.userId()).orElseThrow();
        // resolve roles/perms quickly
        // reuse identity service? build minimal
        var identity = identityQueryService.getIdentity(user.getId());
        String access = jwtService.issueAccessToken(user.getId(), identity.roles(), identity.permissions(), 900, user.getEmail());
        TokenResponse res = new TokenResponse(user.getId(), user.getEmail(), user.getStatus().name(),
                user.isEmailVerified(), identity.roles(), access, rot.refreshToken(), 900);
        return ResponseEntity.ok(ApiResponse.of(res));
    }

    @Operation(summary = "Logout", description = "Authenticated. Revokes the supplied refresh token.")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) LogoutRequest req) {
        if (req != null && req.refreshToken() != null) {
            tokenService.revoke(req.refreshToken());
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Logout all sessions", description = "Authenticated. Revokes all refresh tokens for the user.")
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        tokenService.revokeAll(userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Current user", description = "Authenticated. Returns the current user identity.")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MeResponse>> me(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        User user = userRepository.findById(userId).orElseThrow();
        var identity = identityQueryService.getIdentity(userId);
        // Seller status belongs to the seller service; ask it only for a SELLER.
        String sellerStatus = identity.roles().contains("SELLER")
                ? sellerClient.resolveSellerStatus(userId)
                : null;
        MeResponse res = new MeResponse(user.getId(), user.getEmail(), user.getStatus().name(),
                user.isEmailVerified(), identity.roles(), identity.permissions(), sellerStatus);
        return ResponseEntity.ok(ApiResponse.of(res));
    }
}