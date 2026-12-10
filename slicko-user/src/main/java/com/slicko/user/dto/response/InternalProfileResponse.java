package com.slicko.user.dto.response;

import java.util.UUID;

public record InternalProfileResponse(
        UUID customerId,
        UUID authUserId,
        String email,
        String firstName,
        String lastName,
        String phone,
        boolean emailVerified,
        String status
) {}