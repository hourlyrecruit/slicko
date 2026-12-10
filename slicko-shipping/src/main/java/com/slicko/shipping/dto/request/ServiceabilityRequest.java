package com.slicko.shipping.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** PUT /admin/serviceable-pincodes/{postalCode}. Absent fields default to the documented column defaults. */
public record ServiceabilityRequest(
        @Size(max = 80) String region,
        @Size(max = 80) String state,
        Boolean serviceable,
        @Min(0) @Max(30) Integer expectedMinDays,
        @Min(0) @Max(30) Integer expectedMaxDays) {}
