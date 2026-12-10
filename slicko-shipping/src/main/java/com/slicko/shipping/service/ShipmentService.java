package com.slicko.shipping.service;

import com.slicko.shipping.client.OrderClient;
import com.slicko.shipping.client.SellerClient;
import com.slicko.shipping.client.SellerEligibility;
import com.slicko.shipping.client.SellerOrderSnapshot;
import com.slicko.shipping.dto.request.CarrierUpdateRequest;
import com.slicko.shipping.dto.request.CreateShipmentRequest;
import com.slicko.shipping.dto.response.ShipmentResponse;
import com.slicko.shipping.entity.DeliveryStatusHistory;
import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.enums.FulfilmentType;
import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.mapper.ShipmentMapper;
import com.slicko.shipping.messaging.producer.ShippingEventPublisher;
import com.slicko.shipping.repository.DeliveryHistoryRepository;
import com.slicko.shipping.repository.ShipmentRepository;
import com.slicko.shipping.util.TrackingNumberValidator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shipment creation, carrier/tracking data, ownership and mode enforcement (F-SHP-01, F-SHP-02, F-SHP-08). */
@Service
public class ShipmentService {
    /** "Open" = not CANCELLED / RETURN_TO_ORIGIN, matching uq_shipments_one_open_per_seller_order. */
    static final Set<ShipmentStatus> NOT_OPEN = EnumSet.of(ShipmentStatus.CANCELLED, ShipmentStatus.RETURN_TO_ORIGIN);
    private static final Set<String> CONFIRMED_STATES = Set.of("CONFIRMED", "PROCESSING", "PACKED");

    private final ShipmentRepository shipments;
    private final DeliveryHistoryRepository history;
    private final OrderClient orders;
    private final SellerClient sellers;
    private final ShippingEventPublisher publisher;
    private final ShipmentMapper mapper;
    @PersistenceContext private EntityManager em;

    public ShipmentService(ShipmentRepository shipments, DeliveryHistoryRepository history, OrderClient orders,
                           SellerClient sellers, ShippingEventPublisher publisher, ShipmentMapper mapper) {
        this.shipments = shipments; this.history = history; this.orders = orders;
        this.sellers = sellers; this.publisher = publisher; this.mapper = mapper;
    }

    /** F-SHP-01: a seller creates a shipment for their own SELLER_FULFILLED seller order. */
    @Transactional
    public ShipmentResponse createForSeller(Actor actor, CreateShipmentRequest r) {
        SellerEligibility seller = sellers.requireEligible(actor.userId());
        SellerOrderSnapshot so = orders.getSellerOrder(r.sellerOrderId());
        if (so.sellerId() == null || !so.sellerId().equals(seller.sellerId())) {
            throw new ShippingException(ShippingErrorCode.SELLER_ORDER_NOT_FOUND, "Seller order not found");
        }
        if (!FulfilmentType.SELLER_FULFILLED.name().equals(so.fulfilmentType())) {
            throw new ShippingException(ShippingErrorCode.FULFILMENT_MODE_NOT_PERMITTED,
                    "This seller order is platform-arranged and cannot be shipped by the seller");
        }
        return mapper.toResponse(persistNew(actor, r, so));
    }

    /** F-SHP-01: operations create a shipment for a PLATFORM_ARRANGED seller order. */
    @Transactional
    public ShipmentResponse createPlatformArranged(Actor actor, CreateShipmentRequest r) {
        SellerOrderSnapshot so = orders.getSellerOrder(r.sellerOrderId());
        if (!FulfilmentType.PLATFORM_ARRANGED.name().equals(so.fulfilmentType())) {
            throw new ShippingException(ShippingErrorCode.FULFILMENT_MODE_NOT_PERMITTED,
                    "Seller-fulfilled orders are shipped by the seller");
        }
        return mapper.toResponse(persistNew(actor, r, so));
    }

    private Shipment persistNew(Actor actor, CreateShipmentRequest r, SellerOrderSnapshot so) {
        if (so.status() == null || !CONFIRMED_STATES.contains(so.status())) {
            throw new ShippingException(ShippingErrorCode.SELLER_ORDER_NOT_CONFIRMED, "Seller order is not confirmed");
        }
        if (shipments.existsBySellerOrderIdAndStatusNotIn(so.sellerOrderId(), NOT_OPEN)) {
            throw new ShippingException(ShippingErrorCode.SHIPMENT_ALREADY_EXISTS, "An open shipment already exists for this seller order");
        }
        Shipment s = newShipment(so.orderId(), so.sellerOrderId(), so.sellerId(), FulfilmentType.valueOf(so.fulfilmentType()), actor.userId());
        s.setCarrierName(r.carrierName());
        s.setCarrierCode(r.carrierCode());
        s.setTrackingNumber(r.trackingNumber());
        s.setTrackingUrl(r.trackingUrl());
        s.setEstimatedDeliveryDate(r.estimatedDeliveryDate());
        s = shipments.saveAndFlush(s);
        addHistory(s, null, ShipmentStatus.CREATED, actor, "Shipment created");
        publisher.shipmentCreated(s);
        return s;
    }

    /** F-SHP-08: optional automatic creation for platform-arranged orders (system actor). Idempotent. */
    @Transactional
    public void preCreatePlatformArranged(UUID orderId, UUID sellerOrderId, UUID sellerId) {
        if (shipments.existsBySellerOrderIdAndStatusNotIn(sellerOrderId, NOT_OPEN)) return;
        Shipment s = shipments.saveAndFlush(newShipment(orderId, sellerOrderId, sellerId, FulfilmentType.PLATFORM_ARRANGED, null));
        addHistory(s, null, ShipmentStatus.CREATED, null, "Shipment pre-created on seller order confirmation");
        publisher.shipmentCreated(s);
    }

    /** ORDER_CANCELLED: cancel undispatched (CREATED) shipments of a seller order, or of the whole order. */
    @Transactional
    public void cancelUndispatched(UUID orderId, UUID sellerOrderId) {
        List<Shipment> list = sellerOrderId != null
                ? shipments.findBySellerOrderIdAndStatus(sellerOrderId, ShipmentStatus.CREATED)
                : shipments.findByOrderIdAndStatus(orderId, ShipmentStatus.CREATED);
        for (Shipment s : list) {
            s.setStatus(ShipmentStatus.CANCELLED);
            shipments.save(s);
            addHistory(s, ShipmentStatus.CREATED, ShipmentStatus.CANCELLED, null, "Order cancelled before dispatch");
        }
    }

    /** F-SHP-02: record or correct carrier name, tracking number and URL; status unchanged. */
    @Transactional
    public ShipmentResponse updateCarrier(Actor actor, UUID shipmentId, CarrierUpdateRequest r) {
        Shipment s = loadForActor(actor, shipmentId, true);
        if (s.getStatus().isClosedForEdit()) {
            throw new ShippingException(ShippingErrorCode.SHIPMENT_CLOSED, "Shipment is " + s.getStatus() + " and can no longer be edited");
        }
        if (r.trackingNumber() != null && !TrackingNumberValidator.isValidNumber(r.trackingNumber())) {
            throw new ShippingException(ShippingErrorCode.VALIDATION_FAILED, "trackingNumber must be 4-64 characters: letters, digits, dashes");
        }
        if (r.trackingUrl() != null && !TrackingNumberValidator.isValidUrl(r.trackingUrl())) {
            throw new ShippingException(ShippingErrorCode.VALIDATION_FAILED, "trackingUrl must be an http(s) URL");
        }
        if (r.carrierName() != null) s.setCarrierName(r.carrierName());
        if (r.carrierCode() != null) s.setCarrierCode(r.carrierCode());
        if (r.trackingNumber() != null) s.setTrackingNumber(r.trackingNumber());
        if (r.trackingUrl() != null) s.setTrackingUrl(r.trackingUrl());
        if (r.estimatedDeliveryDate() != null) s.setEstimatedDeliveryDate(r.estimatedDeliveryDate());
        shipments.save(s);
        addHistory(s, s.getStatus(), s.getStatus(), actor, "Carrier/tracking details updated");
        return mapper.toResponse(s);
    }

    /**
     * Loads a shipment for a caller. Platform operators see everything. A seller sees only their own shipments (a
     * foreign id returns 404) and may only act on SELLER_FULFILLED ones; acting also requires an eligible seller.
     */
    @Transactional(readOnly = true)
    public Shipment loadForActor(Actor actor, UUID shipmentPublicId, boolean mutate) {
        Shipment s = shipments.findByPublicId(shipmentPublicId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.NOT_FOUND, "Shipment not found"));
        if (actor.platform()) return s;
        SellerEligibility seller = mutate ? sellers.requireEligible(actor.userId()) : sellers.resolve(actor.userId());
        if (!s.getSellerId().equals(seller.sellerId())) {
            throw new ShippingException(ShippingErrorCode.NOT_FOUND, "Shipment not found");
        }
        if (mutate && s.getFulfilmentType() != FulfilmentType.SELLER_FULFILLED) {
            throw new ShippingException(ShippingErrorCode.FULFILMENT_MODE_NOT_PERMITTED,
                    "A seller can only act on seller-fulfilled shipments");
        }
        return s;
    }

    void addHistory(Shipment s, ShipmentStatus from, ShipmentStatus to, Actor actor, String note) {
        DeliveryStatusHistory h = new DeliveryStatusHistory();
        h.setShipmentId(s.getId());
        h.setFromStatus(from == null ? null : from.name());
        h.setToStatus(to.name());
        h.setActorAuthUserId(actor == null ? null : actor.userId());
        h.setActorRole(actor == null ? "SYSTEM" : actor.roleLabel());
        h.setNote(note == null ? null : (note.length() > 255 ? note.substring(0, 255) : note));
        h.setOccurredAt(Instant.now());
        history.save(h);
    }

    private Shipment newShipment(UUID orderId, UUID sellerOrderId, UUID sellerId, FulfilmentType type, UUID createdBy) {
        Shipment s = new Shipment();
        s.setPublicId(UUID.randomUUID());
        s.setShipmentNumber(nextShipmentNumber());
        s.setOrderId(orderId);
        s.setSellerOrderId(sellerOrderId);
        s.setSellerId(sellerId);
        s.setFulfilmentType(type);
        s.setStatus(ShipmentStatus.CREATED);
        s.setCreatedBy(createdBy);
        return s;
    }

    private String nextShipmentNumber() {
        Number n = (Number) em.createNativeQuery("select nextval('shipment_number_seq')").getSingleResult();
        return String.format("SHP-%d-%06d", java.time.LocalDate.now(ZoneOffset.UTC).getYear(), n.longValue());
    }
}
