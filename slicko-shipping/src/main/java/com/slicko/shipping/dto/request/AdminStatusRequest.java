package com.slicko.shipping.dto.request;

import com.slicko.shipping.enums.ShipmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** POST /admin/shipments/{shipmentId}/status. */
public record AdminStatusRequest(
        @NotNull ShipmentStatus status,
        Instant carrierTimestamp,
        @Size(max = 255) String note,
        @Size(max = 160) String location) {}
