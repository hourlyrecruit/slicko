package com.slicko.shipping.service;

import com.slicko.shipping.enums.TrackingEventCode;
import com.slicko.shipping.util.DedupeKeyFactory;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Builds the duplicate-suppression key for tracking events (a duplicate carrier scan is ignored, not appended twice). */
@Component
public class TrackingDeduplicator {
    public String keyFor(UUID shipmentId, TrackingEventCode code, Instant carrierTimestamp, String suppliedKey) {
        return DedupeKeyFactory.forTracking(shipmentId, code.name(), carrierTimestamp, suppliedKey);
    }
}
