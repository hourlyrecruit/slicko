
package com.slicko.cart.service.impl;

import com.slicko.cart.client.CatalogVariantResponse;
import com.slicko.cart.client.InventoryClient;
import com.slicko.cart.client.ProductClient;
import com.slicko.cart.dto.request.AddItemRequest;
import com.slicko.cart.dto.request.UpdateQuantityRequest;
import com.slicko.cart.dto.response.CartResponse;
import com.slicko.cart.entity.Cart;
import com.slicko.cart.entity.CartItem;
import com.slicko.cart.enums.CartStatus;
import com.slicko.cart.mapper.CartMapper;
import com.slicko.cart.repository.CartItemRepository;
import com.slicko.cart.repository.CartRepository;
import com.slicko.cart.service.CartTotalsCalculator;
import com.slicko.cart.service.QuantityPolicy;
import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.BusinessRuleException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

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

    private CartResponse cartResponse;

    @BeforeEach
    void setUp() {

        customerId = UUID.randomUUID();

        cart = mock(Cart.class);

        cartResponse = mock(CartResponse.class);
    }

    // TEST 1: GET CUSTOMER CART

    @Test
    void getCartShouldReturnCustomerCart() {

        when(cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerId,
                CartStatus.ACTIVE
            ))
            .thenReturn(Optional.of(cart));

        when(cartMapper.toResponse(cart))
            .thenReturn(cartResponse);

        CartResponse response =
            cartService.getCart(customerId);

        assertNotNull(response);
        assertEquals(cartResponse, response);

        verify(cartMapper).toResponse(cart);
    }

    // TEST 2: UPDATE ITEM QUANTITY

    @Test
    void updateQuantityShouldUpdateExistingItem() {

        String sku = "SKU001";

        CartItem item = mock(CartItem.class);

        when(cart.getId()).thenReturn(1L);

        when(cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerId,
                CartStatus.ACTIVE
            ))
            .thenReturn(Optional.of(cart));

        when(cartItemRepository
            .findByCart_IdAndSku(1L, sku))
            .thenReturn(Optional.of(item));

        when(cartRepository.save(cart))
            .thenReturn(cart);

        when(cartMapper.toResponse(cart))
            .thenReturn(cartResponse);

        CartResponse response = cartService.updateQuantity(
            customerId,
            sku,
            new UpdateQuantityRequest(3)
        );

        assertNotNull(response);

        verify(quantityPolicy).validateQuantity(3);
        verify(item).updateQuantity(3);
        verify(totalsCalculator).recalculate(cart);
        verify(cartRepository).save(cart);
    }

    // TEST 3: REMOVE ITEM FROM CART

    @Test
    void removeItemShouldRemoveExistingItem() {

        String sku = "SKU001";

        when(cart.getId()).thenReturn(1L);

        when(cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerId,
                CartStatus.ACTIVE
            ))
            .thenReturn(Optional.of(cart));

        when(cartItemRepository
            .findByCart_IdAndSku(1L, sku))
            .thenReturn(Optional.empty());

        cartService.removeItem(customerId, sku);

        verify(cartItemRepository)
            .findByCart_IdAndSku(1L, sku);

        verify(totalsCalculator).recalculate(cart);

        verify(cartRepository).save(cart);
    }

    // TEST 4: CLEAR CUSTOMER CART

    @Test
    void clearCartShouldRemoveAllItems() {

        when(cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerId,
                CartStatus.ACTIVE
            ))
            .thenReturn(Optional.of(cart));

        cartService.clearCart(customerId);

        verify(cart).clearItems();

        verify(totalsCalculator).recalculate(cart);

        verify(cartRepository).save(cart);
    }

    // TEST 5: INVALID QUANTITY

    @Test
    void updateQuantityShouldRejectInvalidQuantity() {

        assertThrows(
            BusinessRuleException.class,
            () -> cartService.updateQuantity(
                customerId,
                "SKU001",
                new UpdateQuantityRequest(11)
            )
        );

        verifyNoInteractions(cartRepository);
        verifyNoInteractions(cartItemRepository);
    }

    @Test
    void addItemShouldAddNewProductToCart() {

        String sku = "SKU001";

        CatalogVariantResponse product = new CatalogVariantResponse(
            sku,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Test Product",
            "Test Variant",
            UUID.randomUUID(),
            10000L,
            12000L,
            "INR",
            "product-image",
            "ACTIVE",
            true
        );

        @SuppressWarnings("unchecked")
        ApiResponse<List<CatalogVariantResponse>> catalogResponse =
            mock(ApiResponse.class);

        when(productClient.getVariantsBySkus(sku))
            .thenReturn(catalogResponse);

        when(catalogResponse.data())
            .thenReturn(List.of(product));

        when(cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerId,
                CartStatus.ACTIVE
            ))
            .thenReturn(Optional.of(cart));

        when(cart.getId()).thenReturn(1L);
        when(cart.getItems()).thenReturn(new java.util.ArrayList<>());

        when(cartItemRepository.findByCart_IdAndSku(1L, sku))
            .thenReturn(Optional.empty());

        when(cartRepository.save(cart)).thenReturn(cart);

        when(cartMapper.toResponse(cart)).thenReturn(cartResponse);

        CartResponse response = cartService.addItem(
            customerId,
            new AddItemRequest(sku, 2)
        );

        assertNotNull(response);

        verify(quantityPolicy).validateQuantity(2);
        verify(cart).addItem(any(CartItem.class));
        verify(totalsCalculator).recalculate(cart);
        verify(cartRepository).save(cart);
    }

    @Test
    void addItemShouldRejectInactiveProduct() {

        String sku = "SKU002";

        CatalogVariantResponse product = new CatalogVariantResponse(
            sku,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Inactive Product",
            "Test Variant",
            UUID.randomUUID(),
            10000L,
            12000L,
            "INR",
            "product-image",
            "INACTIVE",
            true
        );

        @SuppressWarnings("unchecked")
        ApiResponse<List<CatalogVariantResponse>> catalogResponse =
            mock(ApiResponse.class);

        when(productClient.getVariantsBySkus(sku))
            .thenReturn(catalogResponse);

        when(catalogResponse.data())
            .thenReturn(List.of(product));

        assertThrows(
            BusinessRuleException.class,
            () -> cartService.addItem(
                customerId,
                new AddItemRequest(sku, 2)
            )
        );

        verifyNoInteractions(cartRepository);
        verifyNoInteractions(cartItemRepository);
    }


    @Test
    void addItemShouldRejectIneligibleSeller() {
        String sku = "SKU003";

        CatalogVariantResponse product = new CatalogVariantResponse(
            sku,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Test Product",
            "Test Variant",
            UUID.randomUUID(),
            10000L,
            12000L,
            "INR",
            "product-image",
            "ACTIVE",
            false
        );

        @SuppressWarnings("unchecked")
        ApiResponse<List<CatalogVariantResponse>> catalogResponse =
            mock(ApiResponse.class);

        when(productClient.getVariantsBySkus(sku))
            .thenReturn(catalogResponse);

        when(catalogResponse.data())
            .thenReturn(List.of(product));

        assertThrows(
            BusinessRuleException.class,
            () -> cartService.addItem(
                customerId,
                new AddItemRequest(sku, 2)
            )
        );

        verifyNoInteractions(cartRepository);
        verifyNoInteractions(cartItemRepository);
    }

}
