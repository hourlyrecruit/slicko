package com.slicko.auth.dto.request;

import jakarta.validation.constraints.NotBlank;

public record GrantRoleRequest(@NotBlank String roleCode, String reason) {}