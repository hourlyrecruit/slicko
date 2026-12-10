package com.slicko.shipping.service;

import com.slicko.shipping.client.OrderClient;
import com.slicko.shipping.client.OrderView;
import com.slicko.shipping.client.SellerClient;
import com.slicko.shipping.client.SellerEligibility;
import com.slicko.shipping.dto.response.PagedResponse;
import com.slicko.shipping.dto.response.ShipmentResponse;
import com.slicko.shipping.dto.response.ShipmentSummaryResponse;
import com.slicko.shipping.dto.response.TrackingTimelineResponse;
import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.mapper.ShipmentMapper;
import com.slicko.shipping.mapper.TrackingMapper;
import com.slicko.shipping.repository.ShipmentRepository;
import com.slicko.shipping.repository.TrackingRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side: seller list/detail, admin search, customer tracking view (F-SHP-06) and the internal lookup. */
@Service
public class ShipmentQueryService {
    static final String EMPTY_MESSAGE_KEY = "tracking.preparing_for_dispatch";

    private final ShipmentRepository shipments;
    private final TrackingRepository tracking;
    private final ShipmentService shipmentService;
    private final SellerClient sellers;
    private final OrderClient orders;
    private final ShipmentMapper shipmentMapper;
    private final TrackingMapper trackingMapper;

    public ShipmentQueryService(ShipmentRepository shipments, TrackingRepository tracking, ShipmentService shipmentService,
                                SellerClient sellers, OrderClient orders, ShipmentMapper shipmentMapper, TrackingMapper trackingMapper) {
        this.shipments = shipments; this.tracking = tracking; this.shipmentService = shipmentService;
        this.sellers = sellers; this.orders = orders; this.shipmentMapper = shipmentMapper; this.trackingMapper = trackingMapper;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ShipmentSummaryResponse> sellerShipments(Actor actor, ShipmentStatus status, int page, int size) {
        SellerEligibility seller = sellers.resolve(actor.userId());
        UUID sellerId = seller.sellerId();
        Specification<Shipment> spec = (root, q, cb) -> cb.equal(root.get("sellerId"), sellerId);
        if (status != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        return PagedResponse.of(shipments.findAll(spec, PagedResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(shipmentMapper::toSummary));
    }

    @Transactional(readOnly = true)
    public ShipmentResponse get(Actor actor, UUID shipmentId) {
        return shipmentMapper.toResponse(shipmentService.loadForActor(actor, shipmentId, false));
    }

    @Transactional(readOnly = true)
    public PagedResponse<ShipmentSummaryResponse> adminSearch(ShipmentStatus status, UUID sellerId, UUID orderId, int page, int size) {
        Specification<Shipment> spec = (root, q, cb) -> cb.conjunction();
        if (status != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        if (sellerId != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("sellerId"), sellerId));
        if (orderId != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("orderId"), orderId));
        return PagedResponse.of(shipments.findAll(spec, PagedResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(shipmentMapper::toSummary));
    }

    /** F-SHP-06: ownership is enforced by the Order service (foreign order -> 404); read-only, no address data. */
    @Transactional(readOnly = true)
    public TrackingTimelineResponse customerTracking(Actor actor, UUID orderId) {
        OrderView order = orders.getOrderForCaller(orderId, actor.platformOrSupport());
        Map<UUID, String> sellerNames = new HashMap<>();
        if (order.sellerOrders() != null) {
            order.sellerOrders().forEach(so -> sellerNames.put(so.sellerOrderId(), so.sellerName()));
        }
        List<TrackingTimelineResponse.SellerShipment> out = new ArrayList<>();
        for (Shipment s : shipments.findByOrderIdOrderByCreatedAtAsc(orderId)) {
            List<TrackingTimelineResponse.Event> events = tracking
                    .findByShipmentIdOrderByCarrierTimestampDesc(s.getId()).stream().map(trackingMapper::toTimelineEvent).toList();
            out.add(new TrackingTimelineResponse.SellerShipment(s.getSellerOrderId(), sellerNames.get(s.getSellerOrderId()),
                    s.getShipmentNumber(), s.getStatus().name(), s.getCarrierName(), s.getTrackingNumber(), s.getTrackingUrl(),
                    s.getEstimatedDeliveryDate(), events));
        }
        return new TrackingTimelineResponse(orderId, out, out.isEmpty() ? EMPTY_MESSAGE_KEY : null);
    }

    /** Internal: shipment for a seller order (most recent), used by Order for the tracking summary. */
    @Transactional(readOnly = true)
    public ShipmentResponse bySellerOrder(UUID sellerOrderId) {
        return shipments.findBySellerOrderIdOrderByCreatedAtDesc(sellerOrderId).stream().findFirst()
                .map(shipmentMapper::toResponse)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.NOT_FOUND, "No shipment for this seller order"));
    }
}
