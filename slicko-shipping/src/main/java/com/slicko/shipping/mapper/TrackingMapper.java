package com.slicko.shipping.mapper;

import com.slicko.shipping.dto.response.TrackingEventResponse;
import com.slicko.shipping.dto.response.TrackingTimelineResponse;
import com.slicko.shipping.entity.ShipmentTracking;
import org.springframework.stereotype.Component;

@Component
public class TrackingMapper {
    public TrackingEventResponse toEvent(ShipmentTracking t) {
        return new TrackingEventResponse(t.getTrackingEventCode().name(), t.getDescription(), t.getLocation(), t.getCarrierTimestamp());
    }

    public TrackingTimelineResponse.Event toTimelineEvent(ShipmentTracking t) {
        return new TrackingTimelineResponse.Event(t.getTrackingEventCode().name(), t.getDescription(), t.getLocation(), t.getCarrierTimestamp());
    }
}
