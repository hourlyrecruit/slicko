package com.slicko.shipping.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/** Row of the seller and admin shipment lists. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShipmentSummaryResponse(
        UUID shipmentId, String shipmentNumber, UUID orderId, UUID sellerOrderId, UUID sellerId,
        String fulfilmentType, String status, String carrierName, String trackingNumber, Instant createdAt) {}
