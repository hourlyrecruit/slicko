package com.slicko.auth.controller;

import com.slicko.auth.dto.request.GrantRoleRequest;
import com.slicko.auth.dto.response.IdentityResponse;
import com.slicko.auth.service.IdentityQueryService;
import com.slicko.auth.service.RoleService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Internal identity", description = "Service-to-service identity and role grant. Requires X-Caller-Service.")
@RestController
@RequestMapping("/internal/v1/auth")
public class InternalIdentityController {
    private static final List<String> ALLOWED_CALLERS = List.of("slicko-gateway", "slicko-seller", "slicko-order", "slicko-catalog");

    private final IdentityQueryService identityQueryService;
    private final RoleService roleService;

    public InternalIdentityController(IdentityQueryService identityQueryService, RoleService roleService) {
        this.identityQueryService = identityQueryService;
        this.roleService = roleService;
    }

    private void checkCaller(String caller) {
        if (caller == null || !ALLOWED_CALLERS.contains(caller)) {
            throw new org.springframework.security.access.AccessDeniedException("Caller not allowed");
        }
    }

    @Operation(summary = "Get identity", description = "Internal. Returns roles and permissions for a user.")
    @GetMapping("/users/{userId}")
    public ResponseEntity<ApiResponse<IdentityResponse>> identity(@PathVariable UUID userId,
                                                                  @RequestHeader(value = "X-Caller-Service", required = false) String caller) {
        checkCaller(caller);
        return ResponseEntity.ok(ApiResponse.of(identityQueryService.getIdentity(userId)));
    }

    @Operation(summary = "Grant role", description = "Internal. Grants a role to a user.")
    @PostMapping("/users/{userId}/roles/grant")
    public ResponseEntity<Void> grant(@PathVariable UUID userId, @Valid @RequestBody GrantRoleRequest req,
                                     @RequestHeader(value = "X-Caller-Service", required = false) String caller) {
        checkCaller(caller);
        roleService.grantRole(userId, req, null);
        return ResponseEntity.ok().build();
    }
}