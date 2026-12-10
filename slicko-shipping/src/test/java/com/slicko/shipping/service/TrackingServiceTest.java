package com.slicko.shipping.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.slicko.shipping.dto.request.DispatchRequest;
import com.slicko.shipping.dto.request.TrackingEventRequest;
import com.slicko.shipping.entity.Shipment;
import com.slicko.shipping.entity.ShipmentTracking;
import com.slicko.shipping.enums.FulfilmentType;
import com.slicko.shipping.enums.ShipmentStatus;
import com.slicko.shipping.enums.TrackingEventCode;
import com.slicko.shipping.exception.ShipmentStateException;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.mapper.TrackingMapper;
import com.slicko.shipping.messaging.producer.ShippingEventPublisher;
import com.slicko.shipping.repository.ShipmentRepository;
import com.slicko.shipping.repository.TrackingRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TrackingServiceTest {
    @Mock ShipmentRepository shipments;
    @Mock TrackingRepository tracking;
    @Mock ShipmentService shipmentService;
    @Mock ShippingEventPublisher publisher;
    @Mock TransactionTemplate tx;

    private TrackingService service;
    private final Actor admin = new Actor(UUID.randomUUID(), Set.of("ROLE_ADMIN", "order.cancel.any"));
    private final UUID shipmentId = UUID.randomUUID();

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() {
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback) inv.getArgument(0)).doInTransaction(null));
        when(tracking.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tracking.findByDedupeKey(anyString())).thenReturn(Optional.empty());
        service = new TrackingService(shipments, tracking, shipmentService, new ShipmentStateMachine(),
                new TrackingDeduplicator(), publisher, new TrackingMapper(), tx, "PICKED_UP", 5L);
    }

    private Shipment shipment(ShipmentStatus status, String trackingNumber) {
        Shipment s = new Shipment();
        s.setPublicId(shipmentId);
        s.setOrderId(UUID.randomUUID());
        s.setSellerOrderId(UUID.randomUUID());
        s.setSellerId(UUID.randomUUID());
        s.setFulfilmentType(FulfilmentType.SELLER_FULFILLED);
        s.setStatus(status);
        s.setTrackingNumber(trackingNumber);
        when(shipmentService.loadForActor(any(), eq(shipmentId), eq(true))).thenReturn(s);
        return s;
    }

    private TrackingEventRequest event(TrackingEventCode code) {
        return new TrackingEventRequest(code, "scan", "Bengaluru", Instant.now().minusSeconds(60));
    }

    @Test void deliveryFromCreatedIsRejected() {
        shipment(ShipmentStatus.CREATED, "DL1234");
        assertThatThrownBy(() -> service.record(admin, shipmentId, event(TrackingEventCode.DELIVERED), null))
                .isInstanceOf(ShipmentStateException.class);
    }

    @Test void dispatchWithoutTrackingNumberIsRejected() {
        shipment(ShipmentStatus.CREATED, null);
        assertThatThrownBy(() -> service.dispatch(admin, shipmentId, new DispatchRequest(null, "Hub")))
                .isInstanceOf(ShippingException.class)
                .extracting(e -> ((ShippingException) e).code()).isEqualTo(ShippingErrorCode.TRACKING_REQUIRED);
    }

    @Test void dispatchMovesToPickedUpAndPublishesOrderShipped() {
        Shipment s = shipment(ShipmentStatus.CREATED, "DL1234");
        TrackingService.TrackingResult r = service.dispatch(admin, shipmentId, new DispatchRequest(null, "Hub"));
        assertThat(r.created()).isTrue();
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.PICKED_UP);
        assertThat(s.getShippedAt()).isNotNull();
        verify(publisher).orderShipped(s);
    }

    @Test void deliveryPublishesOrderDeliveredAndSetsDeliveredAt() {
        Shipment s = shipment(ShipmentStatus.OUT_FOR_DELIVERY, "DL1234");
        TrackingService.TrackingResult r = service.record(admin, shipmentId, event(TrackingEventCode.DELIVERED), null);
        assertThat(r.created()).isTrue();
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(s.getDeliveredAt()).isNotNull();
        verify(publisher).orderDelivered(s);
    }

    @Test void regressionFromDeliveredIsRejected() {
        shipment(ShipmentStatus.DELIVERED, "DL1234");
        assertThatThrownBy(() -> service.record(admin, shipmentId, event(TrackingEventCode.IN_TRANSIT), null))
                .isInstanceOf(ShipmentStateException.class);
    }

    @Test void duplicateEventReturnsExistingWithoutNewRow() {
        shipment(ShipmentStatus.IN_TRANSIT, "DL1234");
        ShipmentTracking existing = new ShipmentTracking();
        existing.setTrackingEventCode(TrackingEventCode.IN_TRANSIT);
        existing.setCarrierTimestamp(Instant.now());
        when(tracking.findByDedupeKey(anyString())).thenReturn(Optional.of(existing));
        TrackingService.TrackingResult r = service.record(admin, shipmentId, event(TrackingEventCode.IN_TRANSIT), null);
        assertThat(r.created()).isFalse();
        verify(tracking, never()).saveAndFlush(any());
    }

    @Test void futureTimestampBeyondFiveMinutesIsRejected() {
        shipment(ShipmentStatus.PICKED_UP, "DL1234");
        TrackingEventRequest future = new TrackingEventRequest(TrackingEventCode.IN_TRANSIT, null, null, Instant.now().plusSeconds(3600));
        assertThatThrownBy(() -> service.record(admin, shipmentId, future, null)).isInstanceOf(ShippingException.class);
    }

    @Test void failedDeliveryPublishesDeliveryFailed() {
        Shipment s = shipment(ShipmentStatus.OUT_FOR_DELIVERY, "DL1234");
        service.record(admin, shipmentId, event(TrackingEventCode.FAILED_DELIVERY), null);
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.FAILED_DELIVERY);
        verify(publisher).deliveryFailed(eq(s), any(), anyString());
    }
}
