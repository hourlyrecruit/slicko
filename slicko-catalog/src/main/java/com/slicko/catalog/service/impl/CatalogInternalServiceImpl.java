package com.slicko.catalog.service.impl;

import com.slicko.catalog.client.SellerEligibilityResponse;
import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.dto.request.CheckoutValidationRequest;
import com.slicko.catalog.dto.response.CheckoutValidationResponse;
import com.slicko.catalog.dto.response.VariantLookupResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductImage;
import com.slicko.catalog.entity.ProductVariant;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.repository.ProductVariantRepository;
import com.slicko.catalog.service.CatalogInternalService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogInternalServiceImpl implements CatalogInternalService {

    private static final Logger log = LoggerFactory.getLogger(CatalogInternalServiceImpl.class);

    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final SellerServiceClient sellerClient;

    public CatalogInternalServiceImpl(ProductVariantRepository variantRepository,
                                     ProductImageRepository imageRepository,
                                     SellerServiceClient sellerClient) {
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.sellerClient = sellerClient;
    }

    @Override
    public CheckoutValidationResponse checkoutValidation(CheckoutValidationRequest request) {
        List<CheckoutValidationResponse.CheckoutLineResult> lines = new ArrayList<>();
        List<CheckoutValidationResponse.CheckoutLineResult> rejections = new ArrayList<>();
        boolean allValid = true;

        for (CheckoutValidationRequest.CheckoutLine line : request.lines()) {
            CheckoutValidationResponse.CheckoutLineResult result = validateLine(line);
            lines.add(result);
            if (!result.valid()) {
                allValid = false;
                rejections.add(result);
            }
        }
        return new CheckoutValidationResponse(allValid, lines, rejections);
    }

    private CheckoutValidationResponse.CheckoutLineResult validateLine(CheckoutValidationRequest.CheckoutLine line) {
        String sku = line.sku();
        Integer qty = line.quantity();
        UUID sellerId = line.sellerId();

        ProductVariant variant = variantRepository.findBySku(sku).orElse(null);
        if (variant == null) {
            return reject(sku, "SKU_NOT_FOUND", sellerId);
        }
        Product product = variant.getProduct();
        if (product.getStatus() != ProductStatus.ACTIVE) {
            String code = (product.getStatus().name().equals("INACTIVE"))
                    ? "PRODUCT_INACTIVE" : "PRODUCT_NOT_APPROVED";
            return reject(sku, code, sellerId);
        }
        if (!product.getSellerId().equals(sellerId)) {
            return reject(sku, "SELLER_MISMATCH", sellerId);
        }
        if (qty == null || qty < 1 || qty > 10) {
            return reject(sku, "QUANTITY_LIMIT_EXCEEDED", sellerId);
        }
        SellerEligibilityResponse eligibility = null;
        try {
            var envelope = sellerClient.checkSellerEligibility(sellerId);
            eligibility = envelope == null ? null : envelope.data();
        } catch (Exception exception) {
            // Keep the fail-closed behaviour, but do not hide the cause.
            log.warn("Seller eligibility check failed for seller {}: {}", sellerId, exception.toString());
        }
        if (eligibility == null || !eligibility.eligible()) {
            return reject(sku, "SELLER_NOT_ELIGIBLE", sellerId);
        }

        String imageKey = primaryImageKey(product.getId());
        int taxRate = product.getTaxRateBps() != null ? product.getTaxRateBps() : 0;

        return new CheckoutValidationResponse.CheckoutLineResult(
                sku, true,
                product.getPublicId(), variant.getPublicId(),
                product.getName(), variant.getVariantName(),
                sellerId, null,
                variant.getPricePaise(), variant.getMrpPaise(), variant.getCurrency(),
                taxRate, product.getTaxCode(), imageKey, "SELLER_FULFILLED", null
        );
    }

    private CheckoutValidationResponse.CheckoutLineResult reject(String sku, String reason, UUID sellerId) {
        return new CheckoutValidationResponse.CheckoutLineResult(
                sku, false, null, null, null, null, sellerId, null,
                null, null, null, null, null, null, null, reason
        );
    }

    @Override
    public List<VariantLookupResponse> variantLookup(List<String> skus) {
        List<VariantLookupResponse> result = new ArrayList<>();
        if (skus == null) return result;
        for (String sku : skus) {
            result.add(variantBySku(sku));
        }
        return result;
    }

    @Override
    public VariantLookupResponse variantBySku(String sku) {
        Optional<ProductVariant> opt = variantRepository.findBySku(sku);
        if (opt.isEmpty()) return null;
        ProductVariant variant = opt.get();
        Product product = variant.getProduct();
        String imageKey = primaryImageKey(product.getId());
        int taxRate = product.getTaxRateBps() != null ? product.getTaxRateBps() : 0;
        return new VariantLookupResponse(
                product.getPublicId(), variant.getPublicId(),
                product.getName(), variant.getVariantName(), variant.getSku(),
                product.getSellerId(), variant.getPricePaise(), variant.getMrpPaise(),
                variant.getCurrency(), taxRate, product.getTaxCode(), imageKey, variant.getStatus()
        );
    }

    private String primaryImageKey(Long productId) {
        List<ProductImage> images = imageRepository.findAllByProductIdOrderBySortOrderAscIdAsc(productId);
        for (ProductImage img : images) {
            if (img.isPrimaryImage()) return img.getObjectKey();
        }
        if (!images.isEmpty()) return images.get(0).getObjectKey();
        return null;
    }
}
