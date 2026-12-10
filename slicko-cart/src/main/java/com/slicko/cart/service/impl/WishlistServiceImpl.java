package com.slicko.cart.service.impl;

import com.slicko.cart.client.CatalogVariantResponse;
import com.slicko.cart.client.ProductClient;
import com.slicko.cart.dto.request.WishlistItemRequest;
import com.slicko.cart.dto.response.WishlistItemResponse;
import com.slicko.cart.dto.response.WishlistResponse;
import com.slicko.cart.entity.WishlistItem;
import com.slicko.cart.repository.WishlistRepository;
import com.slicko.cart.service.WishlistService;
import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.UpstreamUnavailableException;

import feign.FeignException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WishlistServiceImpl implements WishlistService {

    private final WishlistRepository wishlistRepository;
    private final ProductClient productClient;

    public WishlistServiceImpl(
        WishlistRepository wishlistRepository,
        ProductClient productClient) {

        this.wishlistRepository = wishlistRepository;
        this.productClient = productClient;
    }

    // GET CUSTOMER WISHLIST

    @Override
    @Transactional(readOnly = true)
    public WishlistResponse getWishlist(UUID customerAuthUserId) {

        List<WishlistItem> items =
            wishlistRepository
                .findAllByCustomerAuthUserIdOrderByCreatedAtDesc(
                    customerAuthUserId
                );

        return buildWishlistResponse(customerAuthUserId, items);
    }

    // ADD ITEM TO WISHLIST

    @Override
    @Transactional
    public WishlistResponse addItem(
        UUID customerAuthUserId,
        WishlistItemRequest request) {

        if (request == null ||
            request.sku() == null ||
            request.sku().isBlank()) {

            throw new BusinessRuleException(
                "SKU is required"
            );
        }

        String sku = request.sku().trim();

        // Validate product through Catalog service.
        CatalogVariantResponse product = getCatalogVariant(sku);

        if (!"ACTIVE".equalsIgnoreCase(product.productStatus())) {

            throw new BusinessRuleException(
                "Product is not active"
            );
        }

        if (!Boolean.TRUE.equals(product.sellerEligible())) {

            throw new BusinessRuleException(
                "Seller is not eligible to sell this product"
            );
        }

        // Check whether the SKU already exists.
        WishlistItem item = wishlistRepository
            .findByCustomerAuthUserIdAndSku(
                customerAuthUserId,
                sku
            )
            .orElse(null);

        if (item != null) {

            // Update the existing item's note.
            item.updateNote(request.note());

        } else {

            // Create a new wishlist item.
            item = new WishlistItem(
                customerAuthUserId,
                sku,
                request.note()
            );
        }

        wishlistRepository.save(item);

        return getWishlist(customerAuthUserId);
    }

    // REMOVE ONE WISHLIST ITEM

    @Override
    @Transactional
    public void removeItem(
        UUID customerAuthUserId,
        String sku) {

        wishlistRepository.deleteByCustomerAuthUserIdAndSku(
            customerAuthUserId,
            sku
        );
    }

    // CLEAR CUSTOMER WISHLIST

    @Override
    @Transactional
    public void clearWishlist(UUID customerAuthUserId) {

        wishlistRepository.deleteAllByCustomerAuthUserId(
            customerAuthUserId
        );
    }

    // CATALOG SERVICE INTEGRATION

    private CatalogVariantResponse getCatalogVariant(String sku) {

        try {

            ApiResponse<List<CatalogVariantResponse>> response =
                productClient.getVariantsBySkus(sku);

            if (response == null || response.data() == null) {

                throw new UpstreamUnavailableException(
                    "Catalog returned an invalid response"
                );
            }

            return response.data()
                .stream()
                .filter(item -> item != null)
                .filter(item -> sku.equals(item.sku()))
                .findFirst()
                .orElseThrow(() ->
                    new NotFoundException(
                        "Product SKU not found: " + sku
                    )
                );

        } catch (FeignException ex) {

            throw new UpstreamUnavailableException(
                "Catalog service is currently unavailable"
            );
        }
    }

    // BUILD WISHLIST RESPONSE

    private WishlistResponse buildWishlistResponse(
        UUID customerAuthUserId,
        List<WishlistItem> items) {

        List<WishlistItemResponse> itemResponses =
            items.stream()
                .map(item -> new WishlistItemResponse(
                    item.getPublicId(),
                    item.getSku(),
                    item.getNote(),
                    item.getCreatedAt()
                ))
                .toList();

        return new WishlistResponse(
            customerAuthUserId,
            itemResponses.size(),
            itemResponses
        );
    }
}
