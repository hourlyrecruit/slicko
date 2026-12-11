
package com.slicko.cart.service.impl;

import com.slicko.cart.client.CatalogVariantResponse;
import com.slicko.cart.client.InventoryAvailabilityResponse;
import com.slicko.cart.client.InventoryClient;
import com.slicko.cart.client.ProductClient;

import com.slicko.cart.dto.request.AddItemRequest;
import com.slicko.cart.dto.request.UpdateQuantityRequest;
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

import com.slicko.cart.service.CartService;
import com.slicko.cart.service.CartTotalsCalculator;
import com.slicko.cart.service.QuantityPolicy;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.UpstreamUnavailableException;

import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class CartServiceImpl implements CartService {

    private static final Logger log =
        LoggerFactory.getLogger(CartServiceImpl.class);

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductClient productClient;
    private final InventoryClient inventoryClient;
    private final QuantityPolicy quantityPolicy;
    private final CartTotalsCalculator totalsCalculator;
    private final CartMapper cartMapper;

    public CartServiceImpl(
        CartRepository cartRepository,
        CartItemRepository cartItemRepository,
        ProductClient productClient,
        InventoryClient inventoryClient,
        QuantityPolicy quantityPolicy,
        CartTotalsCalculator totalsCalculator,
        CartMapper cartMapper
    ) {

        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productClient = productClient;
        this.inventoryClient = inventoryClient;
        this.quantityPolicy = quantityPolicy;
        this.totalsCalculator = totalsCalculator;
        this.cartMapper = cartMapper;
    }

    // =================================================
    // GET CUSTOMER CART
    // =================================================

    @Override
    @Transactional(readOnly = true)
    public CartResponse getCart(UUID customerAuthUserId) {

        Cart cart = findActiveCart(customerAuthUserId)
            .orElseGet(() -> new Cart(customerAuthUserId));

        return cartMapper.toResponse(cart);
    }

    // =================================================
    // ADD ITEM TO CART
    // =================================================

    @Override
    @Transactional
    public CartResponse addItem(
        UUID customerAuthUserId,
        AddItemRequest request
    ) {

        quantityPolicy.validateQuantity(request.quantity());

        // Retrieve product from Catalog.
        CatalogVariantResponse product =
            getCatalogVariant(request.sku());

        // Validate product status.
        if (!"ACTIVE".equalsIgnoreCase(product.productStatus())) {

            throw new BusinessRuleException(
                "Product is not available for purchase"
            );
        }

        // Validate seller eligibility.
        if (!Boolean.TRUE.equals(product.sellerEligible())) {

            throw new BusinessRuleException(
                "Seller is not eligible to sell this product"
            );
        }

        // Validate Catalog price information.
        validateCatalogPrice(product);

        // Find or create customer's active cart.
        Cart cart = findActiveCart(customerAuthUserId)
            .orElseGet(() ->
                cartRepository.save(
                    new Cart(customerAuthUserId)
                )
            );

        // Check whether SKU already exists.
        Optional<CartItem> existingItem =
            cartItemRepository.findByCart_IdAndSku(
                cart.getId(),
                request.sku()
            );

        if (existingItem.isPresent()) {

            CartItem item = existingItem.get();

            int updatedQuantity =
                quantityPolicy.mergeQuantity(
                    item.getQuantity(),
                    request.quantity()
                );

            item.updateQuantity(updatedQuantity);

            item.updatePrice(
                product.unitPricePaise(),
                product.mrpPaise()
            );

            item.setValidationStatus(ValidationStatus.VALID);

        } else {

            quantityPolicy.validateNewLineLimit(
                cart.getItems().size()
            );

            InventorySnapshot inventory =
                getInventorySnapshot(product, request.quantity());

            CartItem newItem = new CartItem(
                product.sku(),
                product.productId(),
                product.variantId(),
                product.sellerId(),
                product.productName(),
                product.variantName(),
                product.imageKey(),
                product.unitPricePaise(),
                product.mrpPaise(),
                request.quantity()
            );

            newItem.setAvailabilityStatus(inventory.status());

            cart.addItem(newItem);
        }

        totalsCalculator.recalculate(cart);

        Cart savedCart = cartRepository.save(cart);

        return cartMapper.toResponse(savedCart);
    }

    // =================================================
    // UPDATE CART ITEM QUANTITY
    // =================================================

    @Override
    @Transactional
    public CartResponse updateQuantity(
        UUID customerAuthUserId,
        String sku,
        UpdateQuantityRequest request
    ) {

        if (request.quantity() == null ||
            request.quantity() < 0 ||
            request.quantity() > 10) {

            throw new BusinessRuleException(
                "Quantity must be between 0 and 10"
            );
        }

        Cart cart = findActiveCart(customerAuthUserId)
            .orElseThrow(() ->
                new NotFoundException("Cart item not found")
            );

        CartItem item = cartItemRepository
            .findByCart_IdAndSku(cart.getId(), sku)
            .orElseThrow(() ->
                new NotFoundException("Cart item not found")
            );

        if (request.quantity() == 0) {

            cart.removeItem(item);

        } else {

            quantityPolicy.validateQuantity(request.quantity());

            item.updateQuantity(request.quantity());
        }

        totalsCalculator.recalculate(cart);

        Cart updatedCart = cartRepository.save(cart);

        return cartMapper.toResponse(updatedCart);
    }

    // =================================================
    // REMOVE ITEM FROM CART
    // =================================================

    @Override
    @Transactional
    public void removeItem(
        UUID customerAuthUserId,
        String sku
    ) {

        Optional<Cart> cartOptional =
            findActiveCart(customerAuthUserId);

        if (cartOptional.isEmpty()) {
            return;
        }

        Cart cart = cartOptional.get();

        cartItemRepository.findByCart_IdAndSku(
            cart.getId(),
            sku
        ).ifPresent(cart::removeItem);

        totalsCalculator.recalculate(cart);

        cartRepository.save(cart);
    }

    // =================================================
    // CLEAR CUSTOMER CART
    // =================================================

    @Override
    @Transactional
    public void clearCart(UUID customerAuthUserId) {

        Optional<Cart> cartOptional =
            findActiveCart(customerAuthUserId);

        if (cartOptional.isEmpty()) {
            return;
        }

        Cart cart = cartOptional.get();

        cart.clearItems();

        totalsCalculator.recalculate(cart);

        cartRepository.save(cart);
    }

    // =================================================
    // VALIDATE CUSTOMER CART
    // =================================================

    @Override
    @Transactional
    public CartValidationResponse validateCart(
        UUID customerAuthUserId
    ) {

        Cart cart = findActiveCart(customerAuthUserId)
            .orElseGet(() -> new Cart(customerAuthUserId));

        List<CartValidationResponse.ValidationLineResponse> lines =
            new ArrayList<>();

        List<String> blockingReasons =
            new ArrayList<>();

        if (cart.getItems().isEmpty()) {

            blockingReasons.add("Cart is empty");

            return new CartValidationResponse(
                cart.getPublicId(),
                false,
                lines,
                blockingReasons,
                Instant.now()
            );
        }

        for (CartItem item : cart.getItems()) {

            Long previousPrice = item.getUnitPricePaise();
            Long currentPrice = null;

            ValidationStatus validationStatus =
                ValidationStatus.VALID;

            // -----------------------------------------
            // 1. Validate Catalog product information
            // -----------------------------------------

            CatalogVariantResponse product = null;

            try {

                product = getCatalogVariant(item.getSku());

            } catch (NotFoundException ex) {

                validationStatus =
                    ValidationStatus.PRODUCT_INACTIVE;

                blockingReasons.add(
                    item.getSku() + ": Product is no longer available"
                );
            }

            if (product != null) {

                currentPrice = product.unitPricePaise();

                // Check product status.
                if (!"ACTIVE".equalsIgnoreCase(product.productStatus())) {

                    validationStatus =
                        ValidationStatus.PRODUCT_INACTIVE;

                    blockingReasons.add(
                        item.getSku() + ": Product is inactive"
                    );
                }

                // Check seller eligibility.
                else if (!Boolean.TRUE.equals(product.sellerEligible())) {

                    validationStatus =
                        ValidationStatus.SELLER_INELIGIBLE;

                    blockingReasons.add(
                        item.getSku() + ": Seller is not eligible"
                    );
                }

                // Check Catalog price information.
                else {

                    validateCatalogPrice(product);

                    // Check whether price has changed.
                    if (!previousPrice.equals(currentPrice)) {

                        validationStatus =
                            ValidationStatus.STALE_PRICE;

                        blockingReasons.add(
                            item.getSku() + ": Product price has changed"
                        );
                    }
                }
            }

            // -----------------------------------------
            // 2. Validate Inventory availability
            // -----------------------------------------

            InventorySnapshot inventory =
                getInventorySnapshot(
                    item.getProductId(),
                    item.getSellerId(),
                    item.getQuantity()
                );

            item.setAvailabilityStatus(inventory.status());

            if (validationStatus == ValidationStatus.VALID) {

                if (inventory.status() ==
                    AvailabilityStatus.OUT_OF_STOCK) {

                    validationStatus =
                        ValidationStatus.OUT_OF_STOCK;

                    blockingReasons.add(
                        item.getSku() + ": Product is out of stock"
                    );

                } else if (inventory.availableQuantity() != null &&
                        inventory.availableQuantity() < item.getQuantity()) {

                    validationStatus =
                        ValidationStatus.OUT_OF_STOCK;

                    blockingReasons.add(
                        item.getSku() +
                            ": Requested quantity exceeds available stock"
                    );

                } else if (inventory.status() ==
                    AvailabilityStatus.UNKNOWN) {

                    validationStatus =
                        ValidationStatus.UNKNOWN;
                }
            }

            // -----------------------------------------
            // 3. Update item validation status
            // -----------------------------------------

            item.setValidationStatus(validationStatus);

            // -----------------------------------------
            // 4. Add validation response line
            // -----------------------------------------

            lines.add(
                new CartValidationResponse.ValidationLineResponse(
                    item.getSku(),
                    validationStatus,
                    previousPrice,
                    currentPrice
                )
            );
        }

        // ---------------------------------------------
        // 5. Recalculate cart totals and save
        // ---------------------------------------------

        totalsCalculator.recalculate(cart);

        cartRepository.save(cart);

        // UNKNOWN inventory is treated as non-blocking
        // here; checkout must still recheck stock.
        boolean checkoutAllowed =
            !lines.isEmpty() && blockingReasons.isEmpty();

        return new CartValidationResponse(
            cart.getPublicId(),
            checkoutAllowed,
            lines,
            blockingReasons,
            Instant.now()
        );
    }

    // =================================================
    // CATALOG SERVICE INTEGRATION
    // =================================================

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
                        "SKU not found: " + sku
                    )
                );

        } catch (FeignException ex) {

            log.error(
                "Catalog service request failed. Status: {}",
                ex.status()
            );

            throw new UpstreamUnavailableException(
                "Catalog service is currently unavailable"
            );
        }
    }

    // =================================================
    // INVENTORY SERVICE INTEGRATION
    // =================================================

    private InventorySnapshot getInventorySnapshot(
        CatalogVariantResponse product,
        Integer quantity
    ) {

        return getInventorySnapshot(
            product.productId(),
            product.sellerId(),
            quantity
        );
    }

    // Returns UNKNOWN when inventory has no stock row for this product and seller.
    // Checkout still checks stock again. This check only gives a hint.
    private InventorySnapshot getInventorySnapshot(
        UUID productId,
        UUID sellerId,
        Integer quantity
    ) {

        int requested = quantity == null ? 1 : quantity;

        try {

            ApiResponse<InventoryAvailabilityResponse> response =
                inventoryClient.getAvailability(productId, sellerId, requested);

            if (response == null || response.data() == null) {

                return new InventorySnapshot(
                    AvailabilityStatus.UNKNOWN,
                    null
                );
            }

            InventoryAvailabilityResponse data = response.data();

            AvailabilityStatus status;

            if (!Boolean.TRUE.equals(data.available())) {

                status = AvailabilityStatus.OUT_OF_STOCK;

            } else if (data.availableQuantity() != null
                && data.availableQuantity() <= 5) {

                status = AvailabilityStatus.LOW_STOCK;

            } else {

                status = AvailabilityStatus.IN_STOCK;
            }

            return new InventorySnapshot(status, data.availableQuantity());

        } catch (FeignException ex) {

            if (ex.status() == 404) {

                log.warn(
                    "No inventory row for product {} seller {}. Using UNKNOWN status.",
                    productId,
                    sellerId
                );

            } else {

                log.warn(
                    "Inventory unavailable for product {} seller {}. Using UNKNOWN status.",
                    productId,
                    sellerId
                );
            }

            return new InventorySnapshot(
                AvailabilityStatus.UNKNOWN,
                null
            );
        } catch (Exception ex) {

            log.warn(
                "Inventory unavailable for product {} seller {}. Using UNKNOWN status.",
                productId,
                sellerId
            );

            return new InventorySnapshot(
                AvailabilityStatus.UNKNOWN,
                null
            );
        }
    }

    // =================================================
    // HELPER METHODS
    // =================================================

    private Optional<Cart> findActiveCart(
        UUID customerAuthUserId
    ) {

        return cartRepository
            .findWithItemsByCustomerAuthUserIdAndStatus(
                customerAuthUserId,
                CartStatus.ACTIVE
            );
    }

    private void validateCatalogPrice(
        CatalogVariantResponse product
    ) {

        if (product.sku() == null ||
            product.productId() == null ||
            product.sellerId() == null ||
            product.unitPricePaise() == null ||
            product.unitPricePaise() <= 0 ||
            product.mrpPaise() == null ||
            product.mrpPaise() < product.unitPricePaise() ||
            !"INR".equals(product.currency())) {

            throw new UpstreamUnavailableException(
                "Catalog returned invalid product information"
            );
        }
    }

    // Internal inventory result.
    private record InventorySnapshot(
        AvailabilityStatus status,
        Integer availableQuantity
    ) {
    }
}
