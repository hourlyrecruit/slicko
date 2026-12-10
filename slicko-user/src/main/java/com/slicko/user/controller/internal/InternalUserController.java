package com.slicko.user.controller.internal;

import com.slicko.common.error.ApiResponse;
import com.slicko.user.dto.response.InternalAddressResponse;
import com.slicko.user.dto.response.InternalProfileResponse;
import com.slicko.user.entity.CustomerAddress;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.service.AddressService;
import com.slicko.user.service.ProfileService;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Internal users", description = "Service-to-service user and address lookup. Requires X-Caller-Service.")
@RestController
@RequestMapping("/internal/v1/users")
public class InternalUserController {
    private final ProfileService profileService;
    private final AddressService addressService;

    public InternalUserController(ProfileService profileService, AddressService addressService) {
        this.profileService = profileService;
        this.addressService = addressService;
    }

    @Operation(summary = "Get profile", description = "Internal.")
    @GetMapping("/{authUserId}")
    public ResponseEntity<ApiResponse<InternalProfileResponse>> profile(@PathVariable UUID authUserId) {
        CustomerProfile p = profileService.getOwn(authUserId); // may throw 404
        InternalProfileResponse res = new InternalProfileResponse(p.getPublicId(), p.getAuthUserId(), p.getEmail(),
                p.getFirstName(), p.getLastName(), p.getPhone(), p.isEmailVerified(), p.getStatus().name());
        return ResponseEntity.ok(ApiResponse.of(res));
    }

    @Operation(summary = "Get address", description = "Internal.")
    @GetMapping("/{authUserId}/addresses/{addressId}")
    public ResponseEntity<ApiResponse<InternalAddressResponse>> address(Authentication auth, @PathVariable UUID authUserId, @PathVariable UUID addressId) {
        if (auth == null || !authUserId.toString().equals(auth.getName())) {
            // return 404 to avoid leaks
            throw new com.slicko.common.error.NotFoundException("ADDRESS_NOT_FOUND");
        }
        CustomerProfile p = profileService.getOwn(authUserId);
        CustomerAddress a = addressService.get(p.getId(), addressId);
        InternalAddressResponse res = new InternalAddressResponse(a.getPublicId(), a.getRecipientName(), a.getPhone(),
                a.getLine1(), a.getLine2(), a.getLandmark(), a.getCity(), a.getState(), a.getPostalCode(), a.getCountryCode());
        return ResponseEntity.ok(ApiResponse.of(res));
    }
}