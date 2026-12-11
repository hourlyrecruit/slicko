package com.slicko.catalog.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.slicko.catalog.client.SellerEligibilityResponse;
import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.dto.request.CheckoutValidationRequest;
import com.slicko.catalog.dto.response.CheckoutValidationResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductVariant;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.repository.ProductVariantRepository;
import com.slicko.common.error.ApiResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Checkout validation must compare the requested seller with the product owner.
 * Before this check, a line with a different sellerId passed catalog validation and
 * failed later at inventory with an unmapped 404, which reached the caller as HTTP 500.
 */
class CatalogCheckoutSellerTest {

    private ProductVariantRepository variants;
    private CatalogInternalServiceImpl service;
    private UUID owner;
    private ProductVariant variant;

    @BeforeEach
    void setUp() {
        variants = mock(ProductVariantRepository.class);
        SellerServiceClient sellers = mock(SellerServiceClient.class);
        service = new CatalogInternalServiceImpl(variants, mock(ProductImageRepository.class), sellers);

        owner = UUID.randomUUID();
        Product product = new Product();
        product.setStatus(ProductStatus.ACTIVE);
        product.setSellerId(owner);
        product.setName("Runner");
        product.setTaxRateBps(1200);
        variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSku("RUN-1");
        variant.setVariantName("Red");
        variant.setPricePaise(10000L);
        variant.setMrpPaise(12000L);
        variant.setCurrency("INR");
        when(variants.findBySku("RUN-1")).thenReturn(Optional.of(variant));

        when(sellers.checkSellerEligibility(any())).thenReturn(ApiResponse.of(
                new SellerEligibilityResponse(owner, "APPROVED", true, "SELLER_FULFILLED", List.of())));
    }

    private CheckoutValidationResponse validate(UUID lineSeller) {
        return service.checkoutValidation(new CheckoutValidationRequest(List.of(
                new CheckoutValidationRequest.CheckoutLine("RUN-1", 1, lineSeller))));
    }

    @Test
    void rejectsLineWhoseSellerDoesNotOwn()
    {
        CheckoutValidationResponse response = validate(UUID.randomUUID());

        assertThat(response.valid()).isFalse();
        assertThat(response.lines().get(0).valid()).isFalse();
        assertThat(response.lines().get(0).reasonCode()).isEqualTo("SELLER_MISMATCH");
    }

    @Test
    void acceptsLineForOwningSeller() {
        CheckoutValidationResponse response = validate(owner);

        assertThat(response.valid()).isTrue();
        assertThat(response.lines().get(0).sellerId()).isEqualTo(owner);
    }
}
