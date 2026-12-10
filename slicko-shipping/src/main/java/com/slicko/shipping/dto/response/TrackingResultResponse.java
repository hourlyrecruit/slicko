package com.slicko.shipping.dto.response;

import java.util.UUID;

/** Body of dispatch / tracking / admin-status responses: shipment id, current status and the event (s6.3-6.5). */
public record TrackingResultResponse(UUID shipmentId, String status, TrackingEventResponse event) {}
