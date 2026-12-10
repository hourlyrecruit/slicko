package com.slicko.shipping.dto.request;

import jakarta.validation.constraints.Size;
import java.time.Instant;

/** POST /shipments/{shipmentId}/dispatch. */
public record DispatchRequest(Instant carrierTimestamp, @Size(max = 160) String location) {}
