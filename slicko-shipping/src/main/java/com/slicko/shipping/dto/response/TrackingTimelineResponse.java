package com.slicko.shipping.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Customer tracking view (shipping-service.md s6.6): shipments grouped by seller order, events newest first. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TrackingTimelineResponse(UUID orderId, List<SellerShipment> shipments, String messageKey) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SellerShipment(UUID sellerOrderId, String sellerName, String shipmentNumber, String status,
                                 String carrierName, String trackingNumber, String trackingUrl,
                                 LocalDate estimatedDeliveryDate, List<Event> events) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Event(String eventCode, String description, String location, Instant occurredAt) {}
}
