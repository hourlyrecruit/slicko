package com.slicko.user.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.user.dto.response.CustomerDetailResponse;
import com.slicko.user.dto.response.AddressResponse;
import com.slicko.user.dto.response.CustomerSummaryResponse;
import com.slicko.user.dto.response.ProfileResponse;
import com.slicko.user.entity.CustomerAddress;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.mapper.AddressMapper;
import com.slicko.user.mapper.ProfileMapper;
import com.slicko.user.service.CustomerQueryService;
import com.slicko.user.service.ProfileService;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Customers (admin)", description = "Customer search and detail. Requires customer.read.")
@RestController
@RequestMapping("/api/v1/admin")
public class CustomerAdminController {
    private final CustomerQueryService queryService;
    private final ProfileService profileService;
    private final com.slicko.user.repository.CustomerAddressRepository addressRepo;

    public CustomerAdminController(CustomerQueryService queryService, ProfileService profileService,
                                   com.slicko.user.repository.CustomerAddressRepository addressRepo) {
        this.queryService = queryService;
        this.profileService = profileService;
        this.addressRepo = addressRepo;
    }

    @Operation(summary = "Search customers", description = "Requires customer.read.")
    @PreAuthorize("hasAuthority('customer.read')")
    @GetMapping("/customers")
    public ResponseEntity<ApiResponse<List<CustomerSummaryResponse>>> list(@RequestParam(required = false) String query,
                                                                           Pageable pageable) {
        Page<CustomerProfile> page = queryService.search(query, pageable);
        List<CustomerSummaryResponse> items = page.getContent().stream().map(p -> new CustomerSummaryResponse(
                p.getPublicId(), p.getFirstName(), p.getLastName(), p.getEmail(),
                mask(p.getPhone()), p.getStatus().name())).toList();
        return ResponseEntity.ok(ApiResponse.of(items, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
    }

    @Operation(summary = "Customer detail", description = "Requires customer.read.")
    @PreAuthorize("hasAuthority('customer.read')")
    @GetMapping("/customers/{customerId}")
    public ResponseEntity<ApiResponse<CustomerDetailResponse>> detail(@PathVariable UUID customerId) {
        CustomerProfile p = profileService.getByPublicId(customerId);
        List<AddressResponse> addrs = addressRepo.findByCustomerIdAndDeletedAtIsNull(p.getId()).stream()
                .map(AddressMapper::toResponse).toList();
        CustomerDetailResponse res = new CustomerDetailResponse(ProfileMapper.toResponse(p), addrs);
        return ResponseEntity.ok(ApiResponse.of(res));
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 4) return phone;
        return "****" + phone.substring(phone.length() - 4);
    }
}