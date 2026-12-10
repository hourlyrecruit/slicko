package com.slicko.user.dto.request;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(min = 1, max = 60) String firstName,
        @Size(min = 1, max = 60) String lastName,
        @Size(min = 1, max = 80) String displayName,
        @Size(min = 8, max = 20) String phone,
        @Size(max = 512) String avatarKey,
        Boolean marketingOptIn
) {}