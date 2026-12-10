package com.slicko.seller.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.seller.dto.request.SubmitApplicationRequest;
import com.slicko.seller.dto.response.ApplicationResponse;
import com.slicko.seller.dto.response.SubmitApplicationResponse;
import com.slicko.seller.service.ApplicationService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Seller-facing application endpoints (F-SELLER-01, F-SELLER-05). */
@Tag(name = "Seller applications", description = "Apply to become a seller and withdraw an application.")
@RestController
@RequestMapping("/api/v1/sellers")
public class SellerApplicationController {

    private final ApplicationService applicationService;

    public SellerApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @Operation(summary = "Apply", description = "Authenticated. Submits a seller application.")
    @PostMapping("/apply")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SubmitApplicationResponse> apply(@AuthenticationPrincipal Jwt jwt,
                                                        @Valid @RequestBody SubmitApplicationRequest request) {
        return ApiResponse.of(applicationService.apply(subject(jwt), request));
    }

    @Operation(summary = "Withdraw application", description = "Authenticated. Withdraws the pending application.")
    @PostMapping("/me/application/withdraw")
    public ApiResponse<ApplicationResponse> withdraw(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.of(applicationService.withdraw(subject(jwt)));
    }

    static UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
