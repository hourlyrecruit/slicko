package com.slicko.shipping.repository;

import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.enums.ShipmentStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ShipmentRepository extends JpaRepository<Shipment, Long>, JpaSpecificationExecutor<Shipment> {
    Optional<Shipment> findByPublicId(UUID publicId);
    List<Shipment> findBySellerOrderIdOrderByCreatedAtDesc(UUID sellerOrderId);
    List<Shipment> findByOrderIdOrderByCreatedAtAsc(UUID orderId);
    /** "Open" = not CANCELLED / RETURN_TO_ORIGIN (matches the partial unique index). */
    boolean existsBySellerOrderIdAndStatusNotIn(UUID sellerOrderId, Collection<ShipmentStatus> closed);
    List<Shipment> findBySellerOrderIdAndStatus(UUID sellerOrderId, ShipmentStatus status);
    List<Shipment> findByOrderIdAndStatus(UUID orderId, ShipmentStatus status);
}
