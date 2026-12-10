package com.slicko.notification.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.notification.dto.request.PreferencesRequest;
import com.slicko.notification.dto.response.PreferenceResponse;
import com.slicko.notification.service.PreferenceService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoints 3-4: the caller's own notification preferences. */
@RestController
@RequestMapping("/api/v1/notification-preferences")
public class PreferenceController {
    private final PreferenceService preferences;

    public PreferenceController(PreferenceService preferences) { this.preferences = preferences; }

    @GetMapping
    public ApiResponse<PreferenceResponse> get(Authentication auth) {
        return ApiResponse.of(preferences.get(UUID.fromString(auth.getName())));
    }

    @PutMapping
    public ApiResponse<PreferenceResponse> update(Authentication auth, @Valid @RequestBody PreferencesRequest request) {
        return ApiResponse.of(preferences.update(UUID.fromString(auth.getName()), request));
    }
}
