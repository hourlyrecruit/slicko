package com.slicko.shipping.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServiceabilityResponse(String postalCode, String region, String state, boolean serviceable,
                                     int expectedMinDays, int expectedMaxDays, Instant updatedAt) {}
