package com.slicko.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateRoleRequest(
        @NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9_]{2,39}$") String code,
        @NotBlank @Size(min = 1, max = 80) String name,
        @Size(max = 255) String description
) {}