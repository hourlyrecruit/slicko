package com.slicko.user.mapper;

import com.slicko.user.dto.response.ProfileResponse;
import com.slicko.user.entity.CustomerProfile;

public final class ProfileMapper {
    private ProfileMapper() {}
    public static ProfileResponse toResponse(CustomerProfile p) {
        return new ProfileResponse(p.getPublicId(), p.getFirstName(), p.getLastName(), p.getDisplayName(),
                p.getEmail(), p.isEmailVerified(), p.getPhone(), p.getAvatarKey(), p.isMarketingOptIn(),
                p.getStatus().name(), p.getCreatedAt(), p.getUpdatedAt());
    }
}