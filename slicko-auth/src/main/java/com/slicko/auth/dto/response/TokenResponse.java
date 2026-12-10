package com.slicko.auth.dto.response;

import java.util.List;
import java.util.UUID;

public record TokenResponse(
        UUID userId,
        String email,
        String status,
        boolean emailVerified,
        List<String> roles,
        String accessToken,
        String refreshToken,
        long expiresIn
) {}