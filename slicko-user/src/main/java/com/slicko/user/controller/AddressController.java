package com.slicko.user.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.user.dto.request.CreateAddressRequest;
import com.slicko.user.dto.request.UpdateAddressRequest;
import com.slicko.user.dto.response.AddressResponse;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.mapper.AddressMapper;
import com.slicko.user.service.AddressService;
import com.slicko.user.service.ProfileService;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Addresses", description = "Delivery addresses for the authenticated customer.")
@RestController
@RequestMapping("/api/v1/users/me/addresses")
public class AddressController {
    private final AddressService addressService;
    private final ProfileService profileService;

    public AddressController(AddressService addressService, ProfileService profileService) {
        this.addressService = addressService;
        this.profileService = profileService;
    }

    private Long customerId(Authentication auth) {
        return profileService.getOwn(UUID.fromString(auth.getName())).getId();
    }

    @Operation(summary = "List addresses", description = "Authenticated.")
    @GetMapping
    public ResponseEntity<ApiResponse<java.util.List<AddressResponse>>> list(Authentication auth, Pageable pageable) {
        Long cid = customerId(auth);
        Page<com.slicko.user.entity.CustomerAddress> page = addressService.list(cid, pageable);
        Page<AddressResponse> mapped = page.map(com.slicko.user.mapper.AddressMapper::toResponse);
        return ResponseEntity.ok(ApiResponse.of(mapped.getContent(), mapped.getNumber(), mapped.getSize(), mapped.getTotalElements(), mapped.getTotalPages()));
    }

    @Operation(summary = "Create address", description = "Authenticated.")
    @PostMapping
    public ResponseEntity<ApiResponse<AddressResponse>> create(Authentication auth, @RequestBody CreateAddressRequest req) {
        Long cid = customerId(auth);
        com.slicko.user.entity.CustomerAddress a = addressService.create(cid, req);
        return ResponseEntity.status(201).body(ApiResponse.of(AddressMapper.toResponse(a)));
    }

    @Operation(summary = "Get address", description = "Authenticated.")
    @GetMapping("/{addressId}")
    public ResponseEntity<ApiResponse<AddressResponse>> get(Authentication auth, @PathVariable UUID addressId) {
        Long cid = customerId(auth);
        com.slicko.user.entity.CustomerAddress a = addressService.get(cid, addressId);
        return ResponseEntity.ok(ApiResponse.of(AddressMapper.toResponse(a)));
    }

    @Operation(summary = "Update address", description = "Authenticated.")
    @PutMapping("/{addressId}")
    public ResponseEntity<ApiResponse<AddressResponse>> update(Authentication auth, @PathVariable UUID addressId, @RequestBody UpdateAddressRequest req) {
        Long cid = customerId(auth);
        com.slicko.user.entity.CustomerAddress a = addressService.update(cid, addressId, req);
        return ResponseEntity.ok(ApiResponse.of(AddressMapper.toResponse(a)));
    }

    @Operation(summary = "Delete address", description = "Authenticated.")
    @DeleteMapping("/{addressId}")
    public ResponseEntity<Void> delete(Authentication auth, @PathVariable UUID addressId) {
        Long cid = customerId(auth);
        addressService.delete(cid, addressId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Set default address", description = "Authenticated.")
    @PutMapping("/{addressId}/default")
    public ResponseEntity<ApiResponse<AddressResponse>> setDefault(Authentication auth, @PathVariable UUID addressId) {
        Long cid = customerId(auth);
        com.slicko.user.entity.CustomerAddress a = addressService.setDefault(cid, addressId);
        return ResponseEntity.ok(ApiResponse.of(AddressMapper.toResponse(a)));
    }
}