package com.slicko.shipping.repository;

import com.slicko.shipping.entity.ShipmentTracking;
import com.slicko.shipping.enums.TrackingEventCode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrackingRepository extends JpaRepository<ShipmentTracking, Long> {
    Optional<ShipmentTracking> findByDedupeKey(String dedupeKey);
    List<ShipmentTracking> findByShipmentIdOrderByCarrierTimestampDesc(Long shipmentId);
    Optional<ShipmentTracking> findFirstByShipmentIdAndTrackingEventCodeOrderByCarrierTimestampDesc(Long shipmentId, TrackingEventCode code);
}
