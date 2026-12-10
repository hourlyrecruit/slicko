package com.slicko.shipping.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** POST /shipments and POST /admin/shipments. The fulfilment type is never accepted from the caller. */
public record CreateShipmentRequest(
        @NotNull UUID sellerOrderId,
        @NotBlank @Size(min = 2, max = 80) String carrierName,
        @Size(max = 40) String carrierCode,
        @Pattern(regexp = "^[A-Za-z0-9-]{4,64}$", message = "must be 4-64 characters: letters, digits, dashes") String trackingNumber,
        @Size(max = 512) @Pattern(regexp = "^https?://\\S+$", message = "must be an http(s) URL") String trackingUrl,
        LocalDate estimatedDeliveryDate) {}
