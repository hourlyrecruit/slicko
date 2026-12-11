package com.slicko.inventory.service;

import com.slicko.inventory.dto.request.CreateStockRequest;
import com.slicko.inventory.dto.response.AvailabilityResponse;
import com.slicko.inventory.dto.response.StockResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.exception.DuplicateStockException;
import com.slicko.inventory.exception.StockNotFoundException;
import com.slicko.inventory.repository.InventoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for the UUID stock product id: seller stock create and lookup use the
 * catalog product UUID, the same id the catalog product API returns.
 */
@ExtendWith(MockitoExtension.class)
class StockServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @Mock
    private MovementLedger movementLedger;

    @Mock
    private LowStockNotifier lowStockNotifier;

    private StockService stockService;

    @BeforeEach
    void setUp() {
        stockService = new StockService(
            inventoryRepository, movementLedger, lowStockNotifier);
    }

    @Test
    void createStockStoresCatalogProductUuid() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        CreateStockRequest request = new CreateStockRequest(
            productId, sellerId, "SKU-UUID-1", 25, 5);

        ArgumentCaptor<Inventory> captor = ArgumentCaptor.forClass(Inventory.class);
        when(inventoryRepository.save(captor.capture()))
            .thenAnswer(invocation -> {
                Inventory saved = invocation.getArgument(0);
                saved.setId(17L);
                return saved;
            });

        StockResponse response = stockService.createStock(request);

        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.sellerId()).isEqualTo(sellerId);
        assertThat(response.sku()).isEqualTo("SKU-UUID-1");
        assertThat(response.totalQuantity()).isEqualTo(25);
        assertThat(response.availableQuantity()).isEqualTo(25);
        assertThat(captor.getValue().getProductId()).isEqualTo(productId);
    }

    @Test
    void createStockWithDuplicateSellerAndSkuFailsWithUuids() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        CreateStockRequest request = new CreateStockRequest(
            productId, sellerId, "SKU-UUID-1", 25, 5);

        when(inventoryRepository.existsBySellerIdAndSku(sellerId, "SKU-UUID-1"))
            .thenReturn(true);

        assertThatThrownBy(() -> stockService.createStock(request))
            .isInstanceOf(DuplicateStockException.class)
            .hasMessageContaining(sellerId.toString())
            .hasMessageContaining("SKU-UUID-1");
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    void lookupByUuidProductAndSellerReturnsStoredRow() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = new Inventory();
        inventory.setId(17L);
        inventory.setProductId(productId);
        inventory.setSellerId(sellerId);
        inventory.setSku("SKU-UUID-1");
        inventory.setTotalQuantity(25);
        inventory.setReservedQuantity(3);
        inventory.setAvailableQuantity(22);
        inventory.setLowStockThreshold(5);
        inventory.setActive(true);

        when(inventoryRepository.findByProductIdAndSellerId(productId, sellerId))
            .thenReturn(Optional.of(inventory));

        StockResponse response = stockService.getStockByProductAndSeller(productId, sellerId);

        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.sellerId()).isEqualTo(sellerId);
        assertThat(response.availableQuantity()).isEqualTo(22);
    }

    @Test
    void lookupByUnknownUuidProductFailsWithUuids() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();

        when(inventoryRepository.findByProductIdAndSellerId(productId, sellerId))
            .thenReturn(Optional.empty());

        assertThatThrownBy(() -> stockService.getStockByProductAndSeller(productId, sellerId))
            .isInstanceOf(StockNotFoundException.class)
            .hasMessageContaining(productId.toString())
            .hasMessageContaining(sellerId.toString());
    }

    @Test
    void availabilityUsesUuidProductId() {
        UUID productId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Inventory inventory = new Inventory();
        inventory.setId(17L);
        inventory.setProductId(productId);
        inventory.setSellerId(sellerId);
        inventory.setSku("SKU-UUID-1");
        inventory.setTotalQuantity(25);
        inventory.setReservedQuantity(3);
        inventory.setAvailableQuantity(22);
        inventory.setLowStockThreshold(5);
        inventory.setActive(true);

        when(inventoryRepository.findByProductIdAndSellerId(productId, sellerId))
            .thenReturn(Optional.of(inventory));

        AvailabilityResponse response = new AvailabilityService(inventoryRepository)
            .checkAvailability(productId, sellerId, 2);

        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.sellerId()).isEqualTo(sellerId);
        assertThat(response.available()).isTrue();
        assertThat(response.availableQuantity()).isEqualTo(22);
    }
}
