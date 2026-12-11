package com.slicko.catalog.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.service.ProductModerationHistoryService;
import com.slicko.catalog.repository.BrandRepository;
import com.slicko.catalog.repository.CategoryRepository;
import com.slicko.catalog.repository.ProductAttributeValueRepository;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.repository.ProductVariantRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Public catalog endpoints must only expose ACTIVE products. DRAFT, PENDING_APPROVAL,
 * REJECTED and INACTIVE products stay visible to the owning seller and to admins, not to
 * anonymous storefront calls.
 */
class ProductVisibilityTest {

    private ProductRepository products;
    private ProductServiceImpl service;

    @BeforeEach
    void setUp() {
        products = mock(ProductRepository.class);
        service = new ProductServiceImpl(
                products,
                mock(CategoryRepository.class),
                mock(BrandRepository.class),
                mock(ProductVariantRepository.class),
                mock(ProductImageRepository.class),
                mock(ProductAttributeValueRepository.class),
                mock(SellerServiceClient.class),
                mock(ProductModerationHistoryService.class));
    }

    private Product product(ProductStatus status) {
        Product p = new Product();
        p.setStatus(status);
        p.setSellerId(UUID.randomUUID());
        p.setName("Test");
        p.setSlug("test-product");
        return p;
    }

    @Test
    void detailHidesInactiveProduct() {
        Product p = product(ProductStatus.INACTIVE);
        when(products.findByPublicId(p.getPublicId())).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.getDetail(p.getPublicId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void detailHidesDraftProduct() {
        Product p = product(ProductStatus.DRAFT);
        when(products.findByPublicId(p.getPublicId())).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.getDetail(p.getPublicId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void detailReturnsActiveProduct() {
        Product p = product(ProductStatus.ACTIVE);
        when(products.findByPublicId(p.getPublicId())).thenReturn(Optional.of(p));

        assertThat(service.getDetail(p.getPublicId()).productId()).isEqualTo(p.getPublicId());
    }

    @Test
    void slugLookupHidesInactiveProduct() {
        Product p = product(ProductStatus.INACTIVE);
        when(products.findBySlug("test-product")).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.getDetailBySlug("test-product"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void searchOnlyQueriesActiveProducts() {
        when(products.findByNameContainingIgnoreCaseAndStatus(
                eq("shoe"), eq(ProductStatus.ACTIVE), any(Pageable.class)))
                .thenReturn(Page.empty());

        assertThat(service.search("shoe", 0, 20)).isEmpty();
        verify(products).findByNameContainingIgnoreCaseAndStatus(
                eq("shoe"), eq(ProductStatus.ACTIVE), any(Pageable.class));
    }
}
