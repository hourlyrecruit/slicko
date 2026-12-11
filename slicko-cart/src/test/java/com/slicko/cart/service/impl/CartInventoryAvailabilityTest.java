package com.slicko.cart.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.slicko.cart.client.CatalogVariantResponse;
import com.slicko.cart.client.InventoryAvailabilityResponse;
import com.slicko.cart.client.InventoryClient;
import com.slicko.cart.client.ProductClient;
import com.slicko.cart.dto.request.AddItemRequest;
import com.slicko.cart.dto.response.CartResponse;
import com.slicko.cart.dto.response.CartValidationResponse;
import com.slicko.cart.entity.Cart;
import com.slicko.cart.entity.CartItem;
import com.slicko.cart.enums.AvailabilityStatus;
import com.slicko.cart.enums.CartStatus;
import com.slicko.cart.enums.ValidationStatus;
import com.slicko.cart.mapper.CartMapper;
import com.slicko.cart.repository.CartItemRepository;
import com.slicko.cart.repository.CartRepository;
import com.slicko.cart.service.CartTotalsCalculator;
import com.slicko.cart.service.QuantityPolicy;
import com.slicko.common.error.ApiResponse;

import feign.FeignException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Cart inventory checks use the productId, sellerId and quantity parameters
 * the inventory service needs. A missing stock row (404) means UNKNOWN
 * availability, and an unknown status never blocks checkout by itself.
 */
@ExtendWith(MockitoExtension.class)
class CartInventoryAvailabilityTest {

    private static final String SKU = "STUB-SKU-RED";
    private static final UUID PRODUCT_ID = UUID.fromString("88888888-8888-4888-8888-888888888888");
    private static final UUID SELLER_ID = UUID.fromString("66666666-6666-4666-8666-666666666666");

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductClient productClient;

    @Mock
    private InventoryClient inventoryClient;

    @Mock
    private QuantityPolicy quantityPolicy;

    @Mock
    private CartTotalsCalculator totalsCalculator;

    @Mock
    private CartMapper cartMapper;

    @InjectMocks
    private CartServiceImpl cartService;

    private UUID customerId;
    private Cart cart;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        cart = new Cart(customerId);
    }

    @Test
    void addItemPassesProductSellerAndQuantity() {
        CatalogVariantResponse product = variant();
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCart_IdAndSku(any(), eq(SKU)))
            .thenReturn(Optional.empty());
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 2))
            .thenReturn(ApiResponse.of(
                new InventoryAvailabilityResponse(PRODUCT_ID, SELLER_ID, SKU, 2, 9, true)));
        CartResponse expected = mock(CartResponse.class);
        when(cartMapper.toResponse(cart)).thenReturn(expected);
        when(cartRepository.save(cart)).thenReturn(cart);

        CartResponse response = cartService.addItem(customerId, new AddItemRequest(SKU, 2));

        assertThat(response).isSameAs(expected);
        verify(inventoryClient).getAvailability(PRODUCT_ID, SELLER_ID, 2);
        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getAvailabilityStatus())
            .isEqualTo(AvailabilityStatus.IN_STOCK);
    }

    @Test
    void addItemMapsShortStockToOutOfStock() {
        CatalogVariantResponse product = variant();
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCart_IdAndSku(any(), eq(SKU)))
            .thenReturn(Optional.empty());
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 2))
            .thenReturn(ApiResponse.of(
                new InventoryAvailabilityResponse(PRODUCT_ID, SELLER_ID, SKU, 2, 1, false)));
        when(cartMapper.toResponse(cart)).thenReturn(mock(CartResponse.class));
        when(cartRepository.save(cart)).thenReturn(cart);

        cartService.addItem(customerId, new AddItemRequest(SKU, 2));

        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getAvailabilityStatus())
            .isEqualTo(AvailabilityStatus.OUT_OF_STOCK);
    }

    @Test
    void addItemMapsMissingStockRowToUnknown() {
        CatalogVariantResponse product = variant();
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCart_IdAndSku(any(), eq(SKU)))
            .thenReturn(Optional.empty());
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 2))
            .thenThrow(FeignException.NotFound.class);
        when(cartMapper.toResponse(cart)).thenReturn(mock(CartResponse.class));
        when(cartRepository.save(cart)).thenReturn(cart);

        cartService.addItem(customerId, new AddItemRequest(SKU, 2));

        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getAvailabilityStatus())
            .isEqualTo(AvailabilityStatus.UNKNOWN);
    }

    @Test
    void validateCartPassesStoredProductSellerAndQuantity() {
        CatalogVariantResponse product = variant();
        CartItem item = new CartItem(
            SKU, PRODUCT_ID, UUID.randomUUID(), SELLER_ID,
            "Test Product", "Red", "img", 10000L, 12000L, 4);
        item.setAvailabilityStatus(AvailabilityStatus.UNKNOWN);
        cart.addItem(item);
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 4))
            .thenReturn(ApiResponse.of(
                new InventoryAvailabilityResponse(PRODUCT_ID, SELLER_ID, SKU, 4, 9, true)));
        when(cartRepository.save(cart)).thenReturn(cart);

        CartValidationResponse response = cartService.validateCart(customerId);

        verify(inventoryClient).getAvailability(PRODUCT_ID, SELLER_ID, 4);
        assertThat(response.checkoutAllowed()).isTrue();
        assertThat(response.lines()).hasSize(1);
        assertThat(response.lines().get(0).validationStatus())
            .isEqualTo(ValidationStatus.VALID);
        assertThat(item.getAvailabilityStatus())
            .isEqualTo(AvailabilityStatus.IN_STOCK);
    }

    @Test
    void validateCartMapsShortStockToOutOfStockBlock() {
        CatalogVariantResponse product = variant();
        CartItem item = new CartItem(
            SKU, PRODUCT_ID, UUID.randomUUID(), SELLER_ID,
            "Test Product", "Red", "img", 10000L, 12000L, 4);
        cart.addItem(item);
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 4))
            .thenReturn(ApiResponse.of(
                new InventoryAvailabilityResponse(PRODUCT_ID, SELLER_ID, SKU, 4, 2, false)));
        when(cartRepository.save(cart)).thenReturn(cart);

        CartValidationResponse response = cartService.validateCart(customerId);

        assertThat(response.checkoutAllowed()).isFalse();
        assertThat(response.lines().get(0).validationStatus())
            .isEqualTo(ValidationStatus.OUT_OF_STOCK);
        assertThat(response.blockingReasons())
            .contains(SKU + ": Product is out of stock");
    }

    @Test
    void validateCartMapsMissingStockRowToUnknownAndDoesNotBlock() {
        CatalogVariantResponse product = variant();
        CartItem item = new CartItem(
            SKU, PRODUCT_ID, UUID.randomUUID(), SELLER_ID,
            "Test Product", "Red", "img", 10000L, 12000L, 4);
        cart.addItem(item);
        when(cartRepository.findWithItemsByCustomerAuthUserIdAndStatus(customerId, CartStatus.ACTIVE))
            .thenReturn(Optional.of(cart));
        when(productClient.getVariantsBySkus(SKU))
            .thenReturn(ApiResponse.of(List.of(product)));
        when(inventoryClient.getAvailability(PRODUCT_ID, SELLER_ID, 4))
            .thenThrow(FeignException.NotFound.class);
        when(cartRepository.save(cart)).thenReturn(cart);

        CartValidationResponse response = cartService.validateCart(customerId);

        assertThat(response.lines()).hasSize(1);
        assertThat(response.lines().get(0).validationStatus())
            .isEqualTo(ValidationStatus.UNKNOWN);
        assertThat(response.checkoutAllowed()).isTrue();
        assertThat(item.getAvailabilityStatus())
            .isEqualTo(AvailabilityStatus.UNKNOWN);
    }

    private static CatalogVariantResponse variant() {
        return new CatalogVariantResponse(
            PRODUCT_ID, UUID.randomUUID(),
            "Test Product", "Red", SKU, SELLER_ID,
            10000L, 12000L, "INR", 1200, "GST12", "img",
            "ACTIVE");
    }
}
