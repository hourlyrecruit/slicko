package com.slicko.user.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.user.dto.request.UpdateProfileRequest;
import com.slicko.user.dto.response.ProfileResponse;
import com.slicko.user.mapper.ProfileMapper;
import com.slicko.user.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Profile", description = "Customer profile for the authenticated user.")
@RestController
@RequestMapping("/api/v1/users")
public class ProfileController {
    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @Operation(summary = "Get profile", description = "Authenticated. Returns the current user's profile.")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> me(Authentication auth) {
        UUID authUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(ApiResponse.of(ProfileMapper.toResponse(profileService.getOwn(authUserId))));
    }

    @Operation(summary = "Replace profile", description = "Authenticated. Replaces the current user's profile.")
    @PutMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> putMe(Authentication auth, @RequestBody UpdateProfileRequest req) {
        UUID authUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(ApiResponse.of(ProfileMapper.toResponse(profileService.updateOwn(authUserId, req, false))));
    }

    @Operation(summary = "Update profile", description = "Authenticated. Partially updates the current user's profile.")
    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> patchMe(Authentication auth, @RequestBody UpdateProfileRequest req) {
        UUID authUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(ApiResponse.of(ProfileMapper.toResponse(profileService.updateOwn(authUserId, req, true))));
    }
}