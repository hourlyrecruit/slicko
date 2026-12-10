package com.slicko.shipping.dto.request;

import com.slicko.shipping.enums.TrackingEventCode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** POST /shipments/{shipmentId}/tracking and POST /admin/shipments/{shipmentId}/tracking. */
public record TrackingEventRequest(
        @NotNull TrackingEventCode eventCode,
        @Size(max = 255) String description,
        @Size(max = 160) String location,
        @NotNull Instant carrierTimestamp) {}
