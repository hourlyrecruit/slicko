package com.slicko.auth.controller;

import com.slicko.auth.dto.request.CreateRoleRequest;
import com.slicko.auth.dto.response.RoleResponse;
import com.slicko.auth.service.RoleService;
import com.slicko.common.error.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Roles (admin)", description = "Manage roles and user role assignments. SUPER_ADMIN only.")
@RestController
@RequestMapping("/api/v1/admin")
public class RoleAdminController {
    private final RoleService roleService;

    public RoleAdminController(RoleService roleService) {
        this.roleService = roleService;
    }

    @Operation(summary = "List roles", description = "SUPER_ADMIN only.")
    @PreAuthorize("hasAuthority('SUPER_ADMIN') or hasRole('SUPER_ADMIN')")
    @GetMapping("/roles")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> listRoles() {
        return ResponseEntity.ok(ApiResponse.of(roleService.listRoles()));
    }

    @Operation(summary = "Create role", description = "SUPER_ADMIN only.")
    @PreAuthorize("hasAuthority('SUPER_ADMIN') or hasRole('SUPER_ADMIN')")
    @PostMapping("/roles")
    public ResponseEntity<ApiResponse<RoleResponse>> createRole(@Valid @RequestBody CreateRoleRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.of(roleService.createRole(req)));
    }

    @Operation(summary = "Assign roles", description = "SUPER_ADMIN only. Replaces the user's roles.")
    @PreAuthorize("hasAuthority('SUPER_ADMIN') or hasRole('SUPER_ADMIN')")
    @PutMapping("/users/{userId}/roles")
    public ResponseEntity<Void> assignRoles(@PathVariable UUID userId, @RequestBody com.slicko.auth.dto.request.AssignRolesRequest req) {
        roleService.assignRoles(userId, req);
        return ResponseEntity.ok().build();
    }
}