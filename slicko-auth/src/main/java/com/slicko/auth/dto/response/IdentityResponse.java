package com.slicko.auth.dto.response;

import java.util.List;
import java.util.UUID;

public record IdentityResponse(
        UUID userId,
        String email,
        String status,
        List<String> roles,
        List<String> permissions,
        boolean emailVerified
) {}