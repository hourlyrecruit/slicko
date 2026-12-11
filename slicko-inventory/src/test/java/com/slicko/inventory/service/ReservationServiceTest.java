package com.slicko.inventory.service;

import com.slicko.inventory.dto.request.ReservationLineRequest;
import com.slicko.inventory.dto.request.ReserveRequest;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.ReservationStatus;
import com.slicko.inventory.repository.InventoryRepository;
import com.slicko.inventory.repository.InventoryReservationRepository;
import com.slicko.mapper.ReservationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Regression test for the inventory/order contract:
 * a reserve request carries a UUID order, UUID seller and SKU lines, and each line is
 * addressed by its UUID public reservation id for commit and release.
 */
@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Mock
    private MovementLedger movementLedger;

    @Mock
    private LowStockNotifier lowStockNotifier;

    private ReservationService reservationService;

    private final List<InventoryReservation> savedReservations = new ArrayList<>();

    @BeforeEach
    void setUp() {
        reservationService = new ReservationService(
            inventoryRepository,
            reservationRepository,
            movementLedger,
            lowStockNotifier,
            new ReservationMapper()
        );
    }

    @Test
    void reserveAcceptsUuidOrderSellerAndSkuAndReturnsPublicIds() {
        UUID orderId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = inventory(sellerId, "SKU-1", 10);

        stubReserve(orderId, sellerId, inventory, "saga-1");

        ReservationResponse response = reservationService.reserveStock(
            request(orderId, sellerId, "SKU-1", 2),
            "saga-1"
        );

        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.status()).isEqualTo("RESERVED");
        assertThat(response.expiresAt()).isAfter(Instant.now());
        assertThat(response.reservations()).hasSize(1);

        UUID reservationId = response.reservations().get(0).reservationId();
        assertThat(reservationId).isNotNull();
        assertThat(response.reservations().get(0).sku()).isEqualTo("SKU-1");
        assertThat(response.reservations().get(0).quantity()).isEqualTo(2);

        assertThat(inventory.getAvailableQuantity()).isEqualTo(8);
        assertThat(inventory.getReservedQuantity()).isEqualTo(2);
        assertThat(savedReservations.get(0).getOrderId()).isEqualTo(orderId);
        assertThat(savedReservations.get(0).getSku()).isEqualTo("SKU-1");
        assertThat(savedReservations.get(0).getReservationKey()).isEqualTo("saga-1");
    }

    @Test
    void commitByPublicReservationIdConsumesReservedStock() {
        UUID orderId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = inventory(sellerId, "SKU-1", 10);

        stubReserve(orderId, sellerId, inventory, "saga-2");

        ReservationResponse reserved = reservationService.reserveStock(
            request(orderId, sellerId, "SKU-1", 2),
            "saga-2"
        );
        UUID reservationId = reserved.reservations().get(0).reservationId();

        InventoryReservation stored = savedReservations.get(0);
        when(reservationRepository.findByPublicIdForUpdate(reservationId))
            .thenReturn(Optional.of(stored));
        when(inventoryRepository.findByIdForUpdate(inventory.getId()))
            .thenReturn(Optional.of(inventory));

        ReservationResponse committed = reservationService.commitReservation(reservationId);

        assertThat(committed.status()).isEqualTo("COMMITTED");
        assertThat(stored.getStatus()).isEqualTo(ReservationStatus.COMMITTED);
        assertThat(inventory.getTotalQuantity()).isEqualTo(8);
        assertThat(inventory.getReservedQuantity()).isZero();
        assertThat(inventory.getAvailableQuantity()).isEqualTo(8);
    }

    @Test
    void releaseByPublicReservationIdRestoresAvailableStock() {
        UUID orderId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = inventory(sellerId, "SKU-1", 10);

        stubReserve(orderId, sellerId, inventory, "saga-3");

        ReservationResponse reserved = reservationService.reserveStock(
            request(orderId, sellerId, "SKU-1", 3),
            "saga-3"
        );
        UUID reservationId = reserved.reservations().get(0).reservationId();

        InventoryReservation stored = savedReservations.get(0);
        when(reservationRepository.findByPublicIdForUpdate(reservationId))
            .thenReturn(Optional.of(stored));
        when(inventoryRepository.findByIdForUpdate(inventory.getId()))
            .thenReturn(Optional.of(inventory));

        ReservationResponse released = reservationService.releaseReservation(
            reservationId, "Payment failed");

        assertThat(released.status()).isEqualTo("RELEASED");
        assertThat(stored.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(inventory.getReservedQuantity()).isZero();
        assertThat(inventory.getAvailableQuantity()).isEqualTo(10);
        assertThat(inventory.getTotalQuantity()).isEqualTo(10);
    }

    @Test
    void retriedReserveReturnsTheOriginalReservation() {
        UUID orderId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = inventory(sellerId, "SKU-1", 10);

        stubReserve(orderId, sellerId, inventory, "saga-4");

        ReservationResponse first = reservationService.reserveStock(
            request(orderId, sellerId, "SKU-1", 1),
            "saga-4"
        );

        when(reservationRepository.findByReservationKey("saga-4"))
            .thenReturn(List.of(savedReservations.get(0)));

        ReservationResponse replay = reservationService.reserveStock(
            request(orderId, sellerId, "SKU-1", 1),
            "saga-4"
        );

        assertThat(replay.reservations()).hasSize(1);
        assertThat(replay.reservations().get(0).reservationId())
            .isEqualTo(first.reservations().get(0).reservationId());
        assertThat(inventory.getAvailableQuantity()).isEqualTo(9);
    }

    private void stubReserve(
        UUID orderId,
        UUID sellerId,
        Inventory inventory,
        String reservationKey
    ) {
        when(reservationRepository.findByReservationKey(reservationKey))
            .thenReturn(List.of());
        when(reservationRepository.findByOrderId(orderId)).thenReturn(List.of());
        when(inventoryRepository.findBySellerAndSkuForUpdate(sellerId, inventory.getSku()))
            .thenReturn(Optional.of(inventory));
        when(reservationRepository.save(any(InventoryReservation.class)))
            .thenAnswer(invocation -> {
                InventoryReservation reservation = invocation.getArgument(0);
                reservation.setId((long) (savedReservations.size() + 1));
                savedReservations.add(reservation);
                return reservation;
            });
        when(inventoryRepository.save(any(Inventory.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private ReserveRequest request(
        UUID orderId,
        UUID sellerId,
        String sku,
        int quantity
    ) {
        return new ReserveRequest(
            orderId,
            15,
            List.of(new ReservationLineRequest(sellerId, sku, quantity))
        );
    }

    private Inventory inventory(UUID sellerId, String sku, int quantity) {
        Inventory inventory = new Inventory();
        inventory.setId(1L);
        inventory.setProductId(UUID.randomUUID());
        inventory.setSellerId(sellerId);
        inventory.setSku(sku);
        inventory.setTotalQuantity(quantity);
        inventory.setReservedQuantity(0);
        inventory.setAvailableQuantity(quantity);
        inventory.setLowStockThreshold(1);
        inventory.setActive(true);
        return inventory;
    }
}
