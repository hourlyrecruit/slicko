package com.slicko.shipping.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShipmentResponse(
        UUID shipmentId, String shipmentNumber, UUID orderId, UUID sellerOrderId, UUID sellerId,
        String fulfilmentType, String status, String carrierName, String carrierCode,
        String trackingNumber, String trackingUrl, LocalDate estimatedDeliveryDate,
        Instant shippedAt, Instant deliveredAt, Instant createdAt) {}
