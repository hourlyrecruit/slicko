package com.slicko.shipping.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/** Seller GET /internal/v1/sellers/by-user/{authUserId}/eligibility. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SellerEligibility(UUID sellerId, String status, boolean eligible, String fulfilmentType) {}
