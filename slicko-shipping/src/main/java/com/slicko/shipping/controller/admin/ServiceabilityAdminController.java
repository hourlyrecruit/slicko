package com.slicko.shipping.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.shipping.dto.request.ServiceabilityRequest;
import com.slicko.shipping.dto.response.PagedResponse;
import com.slicko.shipping.dto.response.ServiceabilityResponse;
import com.slicko.shipping.service.ServiceabilityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Endpoints 11-12: serviceable pincode reference data. */
@RestController
@RequestMapping("/api/v1/admin/serviceable-pincodes")
public class ServiceabilityAdminController {
    private final ServiceabilityService service;

    public ServiceabilityAdminController(ServiceabilityService service) { this.service = service; }

    /** 11. GET - list with filters (permission order.read.all). */
    @GetMapping
    @PreAuthorize("hasAuthority('order.read.all')")
    public PagedResponse<ServiceabilityResponse> list(@RequestParam(required = false) Boolean serviceable,
            @RequestParam(required = false) String state,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(serviceable, state, page, size);
    }

    /** 12. PUT /{postalCode} - upsert; 201 when created, 200 when updated (permission order.cancel.any). */
    @PutMapping("/{postalCode}")
    @PreAuthorize("hasAuthority('order.cancel.any')")
    public ResponseEntity<ApiResponse<ServiceabilityResponse>> upsert(@PathVariable String postalCode,
                                                                      @Valid @RequestBody ServiceabilityRequest request) {
        ServiceabilityService.UpsertResult r = service.upsert(postalCode, request);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(ApiResponse.of(r.body()));
    }
}
