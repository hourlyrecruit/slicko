package com.slicko.shipping.service;

import com.slicko.shipping.dto.request.AdminStatusRequest;
import com.slicko.shipping.dto.request.DispatchRequest;
import com.slicko.shipping.dto.request.TrackingEventRequest;
import com.slicko.shipping.dto.response.TrackingEventResponse;
import com.slicko.shipping.dto.response.TrackingResultResponse;
import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.entity.ShipmentTracking;
import com.slicko.shipping.enums.ShipmentSource;
import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.enums.TrackingEventCode;
import com.slicko.shipping.exception.ShipmentStateException;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.mapper.TrackingMapper;
import com.slicko.shipping.messaging.producer.ShippingEventPublisher;
import com.slicko.shipping.repository.ShipmentRepository;
import com.slicko.shipping.repository.TrackingRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Dispatch, tracking events and administrative status changes (F-SHP-03, F-SHP-04, F-SHP-05). One code path appends the
 * (deduplicated) event, validates the transition, updates the shipment, writes history and queues the outbox event.
 */
@Service
public class TrackingService {
    /** Result with a flag: true when a new event row was written (201), false for duplicate/idempotent (200). */
    public record TrackingResult(TrackingResultResponse body, boolean created) {}

    private final ShipmentRepository shipments;
    private final TrackingRepository tracking;
    private final ShipmentService shipmentService;
    private final ShipmentStateMachine stateMachine;
    private final TrackingDeduplicator deduplicator;
    private final ShippingEventPublisher publisher;
    private final TrackingMapper mapper;
    private final TransactionTemplate tx;
    private final ShipmentStatus shippedOn;
    private final long maxFutureMinutes;

    public TrackingService(ShipmentRepository shipments, TrackingRepository tracking, ShipmentService shipmentService,
                           ShipmentStateMachine stateMachine, TrackingDeduplicator deduplicator,
                           ShippingEventPublisher publisher, TrackingMapper mapper, TransactionTemplate tx,
                           @Value("${slicko.shipping.order-shipped-on-status:PICKED_UP}") String shippedOn,
                           @Value("${slicko.shipping.max-future-minutes:5}") long maxFutureMinutes) {
        this.shipments = shipments; this.tracking = tracking; this.shipmentService = shipmentService;
        this.stateMachine = stateMachine; this.deduplicator = deduplicator; this.publisher = publisher;
        this.mapper = mapper; this.tx = tx;
        this.shippedOn = ShipmentStatus.valueOf(shippedOn);
        this.maxFutureMinutes = maxFutureMinutes;
    }

    /** F-SHP-03: PICKED_UP, tracking number required, ORDER_SHIPPED published. */
    public TrackingResult dispatch(Actor actor, UUID shipmentId, DispatchRequest r) {
        Instant ts = r.carrierTimestamp() != null ? r.carrierTimestamp() : Instant.now();
        String key = deduplicator.keyFor(shipmentId, TrackingEventCode.PICKED_UP, ts, null);
        return run(key, () -> {
            Shipment s = shipmentService.loadForActor(actor, shipmentId, true);
            if (s.getStatus() != ShipmentStatus.CREATED) {
                throw new ShipmentStateException("Shipment cannot be dispatched from " + s.getStatus());
            }
            return apply(s, actor, sourceOf(actor), TrackingEventCode.PICKED_UP, "Picked up", r.location(), ts, key, null);
        });
    }

    /** F-SHP-04: append an event (deduplicated) and advance the status when the code implies one. */
    public TrackingResult record(Actor actor, UUID shipmentId, TrackingEventRequest r, String suppliedKey) {
        String key = deduplicator.keyFor(shipmentId, r.eventCode(), r.carrierTimestamp(), suppliedKey);
        return run(key, () -> {
            Shipment s = shipmentService.loadForActor(actor, shipmentId, true);
            return apply(s, actor, sourceOf(actor), r.eventCode(), r.description(), r.location(), r.carrierTimestamp(), key, null);
        });
    }

    /** F-SHP-05 / admin status transition (POST /admin/shipments/{id}/status). */
    public TrackingResult adminStatus(Actor actor, UUID shipmentId, AdminStatusRequest r) {
        Instant ts = r.carrierTimestamp() != null ? r.carrierTimestamp() : Instant.now();
        ShipmentStatus target = r.status();
        TrackingEventCode code = target.toEventCode();
        String key = code == null ? null : deduplicator.keyFor(shipmentId, code, ts, null);
        return run(key, () -> {
            Shipment s = shipmentService.loadForActor(actor, shipmentId, true);
            if (target == ShipmentStatus.CREATED) {
                throw new ShipmentStateException("A shipment cannot be moved back to CREATED");
            }
            if (target == ShipmentStatus.CANCELLED) {
                stateMachine.assertTransition(s.getStatus(), ShipmentStatus.CANCELLED);
                ShipmentStatus from = s.getStatus();
                s.setStatus(ShipmentStatus.CANCELLED);
                shipments.save(s);
                shipmentService.addHistory(s, from, ShipmentStatus.CANCELLED, actor, r.note());
                return new TrackingResult(new TrackingResultResponse(s.getPublicId(), s.getStatus().name(), null), true);
            }
            if (s.getStatus() == ShipmentStatus.DELIVERED && target == ShipmentStatus.DELIVERED) {
                return deliveredAgain(s, actor, ts, r.note());
            }
            return apply(s, actor, ShipmentSource.ADMIN, code, r.note(), r.location(), ts, key, r.note());
        });
    }

    // ------------------------------------------------------------------------------------------------------------

    private TrackingResult deliveredAgain(Shipment s, Actor actor, Instant ts, String note) {
        if (note != null && !note.isBlank() && (s.getDeliveredAt() == null || !s.getDeliveredAt().equals(ts))) {
            s.setDeliveredAt(ts);
            shipments.save(s);
            shipmentService.addHistory(s, ShipmentStatus.DELIVERED, ShipmentStatus.DELIVERED, actor, "Administrative correction: " + note);
        }
        TrackingEventResponse ev = tracking
                .findFirstByShipmentIdAndTrackingEventCodeOrderByCarrierTimestampDesc(s.getId(), TrackingEventCode.DELIVERED)
                .map(mapper::toEvent).orElse(null);
        return new TrackingResult(new TrackingResultResponse(s.getPublicId(), s.getStatus().name(), ev), false);
    }

    private TrackingResult apply(Shipment s, Actor actor, ShipmentSource source, TrackingEventCode code, String description,
                                 String location, Instant ts, String key, String note) {
        if (ts.isAfter(Instant.now().plus(Duration.ofMinutes(maxFutureMinutes)))) {
            throw new ShippingException(ShippingErrorCode.VALIDATION_FAILED,
                    "carrierTimestamp may not be in the future by more than " + maxFutureMinutes + " minutes");
        }
        Optional<ShipmentTracking> existing = tracking.findByDedupeKey(key);
        if (existing.isPresent()) return duplicate(s, existing.get());

        ShipmentStatus current = s.getStatus();
        ShipmentStatus target = code.toStatus();
        if (current == ShipmentStatus.DELIVERED && target == ShipmentStatus.DELIVERED) {
            return deliveredAgain(s, actor, ts, null);                    // already delivered: 200, idempotent
        }
        boolean change = current != target;
        if (change) {
            stateMachine.assertTransition(current, target);
            if (target == ShipmentStatus.PICKED_UP && (s.getTrackingNumber() == null || s.getTrackingNumber().isBlank())) {
                throw new ShippingException(ShippingErrorCode.TRACKING_REQUIRED, "Tracking number is required before dispatch");
            }
        }

        ShipmentTracking t = new ShipmentTracking();
        t.setShipmentId(s.getId());
        t.setTrackingEventCode(code);
        t.setStatusAfter(target.name());
        t.setDescription(description);
        t.setLocation(location);
        t.setCarrierTimestamp(ts);
        t.setSource(source);
        t.setDedupeKey(key);
        t.setRecordedBy(actor.userId());
        t = tracking.saveAndFlush(t);

        if (change) {
            s.setStatus(target);
            if (target == ShipmentStatus.PICKED_UP && s.getShippedAt() == null) s.setShippedAt(ts);
            if (target == ShipmentStatus.DELIVERED) s.setDeliveredAt(ts);
            shipments.save(s);
            shipmentService.addHistory(s, current, target, actor, note != null ? note : description);
            publishFor(s, target, ts, description);
        }
        return new TrackingResult(new TrackingResultResponse(s.getPublicId(), s.getStatus().name(), mapper.toEvent(t)), true);
    }

    private void publishFor(Shipment s, ShipmentStatus target, Instant ts, String description) {
        if (target == shippedOn) publisher.orderShipped(s);
        switch (target) {
            case DELIVERED -> publisher.orderDelivered(s);
            case FAILED_DELIVERY -> publisher.deliveryFailed(s, ts, description != null ? description : "DELIVERY_ATTEMPT_FAILED");
            case RETURN_TO_ORIGIN -> publisher.deliveryFailed(s, ts, "RETURNED_TO_ORIGIN");
            default -> { }
        }
    }

    private TrackingResult duplicate(Shipment s, ShipmentTracking t) {
        return new TrackingResult(new TrackingResultResponse(s.getPublicId(), s.getStatus().name(), mapper.toEvent(t)), false);
    }

    private ShipmentSource sourceOf(Actor actor) { return actor.platform() ? ShipmentSource.ADMIN : ShipmentSource.SELLER; }

    /** Runs in one transaction; a concurrent duplicate (unique dedupe key) resolves to the existing event. */
    private TrackingResult run(String dedupeKey, Supplier<TrackingResult> work) {
        try {
            return tx.execute(status -> work.get());
        } catch (DataIntegrityViolationException e) {
            if (dedupeKey == null) throw e;
            return tx.execute(status -> {
                ShipmentTracking t = tracking.findByDedupeKey(dedupeKey).orElseThrow(() -> e);
                Shipment s = shipments.findById(t.getShipmentId()).orElseThrow(() -> e);
                return duplicate(s, t);
            });
        }
    }
}
