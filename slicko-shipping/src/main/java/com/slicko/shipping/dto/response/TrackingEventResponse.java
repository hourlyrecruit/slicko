package com.slicko.shipping.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TrackingEventResponse(String eventCode, String description, String location, Instant carrierTimestamp) {}
