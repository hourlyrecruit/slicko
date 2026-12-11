package com.slicko.cart.service.impl;

import com.slicko.cart.client.CatalogVariantResponse;
import com.slicko.cart.client.ProductClient;
import com.slicko.cart.dto.request.WishlistItemRequest;
import com.slicko.cart.dto.response.WishlistResponse;
import com.slicko.cart.entity.WishlistItem;
import com.slicko.cart.repository.WishlistRepository;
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
class WishlistServiceImplTest {

    @Mock
    private WishlistRepository wishlistRepository;

    @Mock
    private ProductClient productClient;

    @InjectMocks
    private WishlistServiceImpl wishlistService;

    private UUID customerId;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
    }

    @Test
    void getWishlistShouldReturnCustomerWishlist() {

        WishlistItem item = new WishlistItem(
            customerId,
            "SKU001",
            "Buy later"
        );

        when(wishlistRepository
            .findAllByCustomerAuthUserIdOrderByCreatedAtDesc(customerId))
            .thenReturn(List.of(item));

        WishlistResponse response =
            wishlistService.getWishlist(customerId);

        assertNotNull(response);
        assertEquals(customerId, response.customerAuthUserId());
        assertEquals(1, response.totalItems());
        assertEquals("SKU001", response.items().get(0).sku());

        verify(wishlistRepository)
            .findAllByCustomerAuthUserIdOrderByCreatedAtDesc(customerId);
    }

    @Test
    void clearWishlistShouldDeleteAllCustomerItems() {

        wishlistService.clearWishlist(customerId);

        verify(wishlistRepository)
            .deleteAllByCustomerAuthUserId(customerId);
    }

    @Test
    void removeItemShouldDeleteRequestedSku() {

        wishlistService.removeItem(customerId, "SKU001");

        verify(wishlistRepository)
            .deleteByCustomerAuthUserIdAndSku(
                customerId,
                "SKU001"
            );
    }

    @Test
    void addExistingSkuShouldUpdateNoteInsteadOfCreatingDuplicate() {

        String sku = "SKU001";

        CatalogVariantResponse product = new CatalogVariantResponse(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Test Product",
            "Test Variant",
            sku,
            UUID.randomUUID(),
            10000L,
            12000L,
            "INR",
            1200,
            "GST12",
            "product-image",
            "ACTIVE"
        );

        @SuppressWarnings("unchecked")
        ApiResponse<List<CatalogVariantResponse>> catalogResponse =
            mock(ApiResponse.class);

        when(productClient.getVariantsBySkus(sku))
            .thenReturn(catalogResponse);

        when(catalogResponse.data())
            .thenReturn(List.of(product));

        WishlistItem existingItem = new WishlistItem(
            customerId,
            sku,
            "Old note"
        );

        when(wishlistRepository.findByCustomerAuthUserIdAndSku(
            customerId, sku))
            .thenReturn(Optional.of(existingItem));

        when(wishlistRepository
            .findAllByCustomerAuthUserIdOrderByCreatedAtDesc(customerId))
            .thenReturn(List.of(existingItem));

        WishlistResponse response = wishlistService.addItem(
            customerId,
            new WishlistItemRequest(sku, "Updated note")
        );

        assertEquals("Updated note", existingItem.getNote());
        assertEquals(1, response.totalItems());

        verify(wishlistRepository).save(existingItem);
        verify(wishlistRepository, never()).save(
            argThat(item -> item != existingItem)
        );
    }

    @Test
    void addInactiveProductShouldThrowBusinessRuleException() {

        String sku = "SKU002";

        CatalogVariantResponse inactiveProduct = new CatalogVariantResponse(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Inactive Product",
            "Test Variant",
            sku,
            UUID.randomUUID(),
            10000L,
            12000L,
            "INR",
            1200,
            "GST12",
            "product-image",
            "INACTIVE"
        );

        @SuppressWarnings("unchecked")
        ApiResponse<List<CatalogVariantResponse>> catalogResponse =
            mock(ApiResponse.class);

        when(productClient.getVariantsBySkus(sku))
            .thenReturn(catalogResponse);

        when(catalogResponse.data())
            .thenReturn(List.of(inactiveProduct));

        assertThrows(
            BusinessRuleException.class,
            () -> wishlistService.addItem(
                customerId,
                new WishlistItemRequest(sku, "Buy later")
            )
        );

        verify(wishlistRepository, never()).save(any());
    }

}
