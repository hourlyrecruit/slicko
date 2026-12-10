package com.slicko.user.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProfileResponse(
        UUID customerId,
        String firstName,
        String lastName,
        String displayName,
        String email,
        boolean emailVerified,
        String phone,
        String avatarKey,
        boolean marketingOptIn,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {}