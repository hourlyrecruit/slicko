package com.slicko.auth.dto.response;

import java.util.List;
import java.util.UUID;

public record MeResponse(
        UUID userId,
        String email,
        String status,
        boolean emailVerified,
        List<String> roles,
        List<String> permissions,
        String sellerStatus
) {}