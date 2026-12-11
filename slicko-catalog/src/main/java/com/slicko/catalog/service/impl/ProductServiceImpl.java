package com.slicko.catalog.service.impl;

import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.dto.response.ProductSummaryResponse;
import com.slicko.catalog.mapper.ProductMapper;
import com.slicko.catalog.service.*;
import com.slicko.catalog.repository.*;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.entity.*;
import com.slicko.catalog.enums.*;
import com.slicko.catalog.dto.request.*;
import com.slicko.catalog.dto.response.*;
import com.slicko.catalog.mapper.*;
import com.slicko.catalog.exception.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;

import java.util.*;

@Service
@Transactional
public class ProductServiceImpl implements ProductService {
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final ProductVariantRepository variants;
    private final ProductImageRepository images;
    private final ProductAttributeValueRepository attributeValues;
    private final SellerServiceClient sellerClient;
    private final ProductModerationHistoryService historyService;

    public ProductServiceImpl(ProductRepository p, CategoryRepository c, BrandRepository b,
                             ProductVariantRepository v, ProductImageRepository images,
                             ProductAttributeValueRepository attributeValues,
                             SellerServiceClient sellerClient,
                             ProductModerationHistoryService historyService) {
        products = p;
        categories = c;
        brands = b;
        variants = v;
        this.images = images;
        this.attributeValues = attributeValues;
        this.sellerClient = sellerClient;
        this.historyService = historyService;
    }

    private UUID currentSellerId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        UUID userId = UUID.fromString(auth.getName());
        var envelope = sellerClient.checkSellerEligibilityByUser(userId);
        var resp = envelope == null ? null : envelope.data();
        if (resp == null || !resp.eligible() || resp.sellerId() == null)
            throw new BadRequestException("Seller is not eligible");
        return resp.sellerId();
    }

    public ProductResponse create(CreateProductRequest r) {
        if (products.existsBySlug(r.slug())) throw new BadRequestException("Product slug already exists");
        Product p = new Product();
        p.setSellerId(currentSellerId());
        p.setCategory(categories.findByPublicId(r.categoryId()).orElseThrow(() -> new ResourceNotFoundException("Category not found")));
        if (!p.getCategory().isActive()) throw new BadRequestException("Category is inactive");
        if (r.brandId() != null)
            p.setBrand(brands.findByPublicId(r.brandId()).orElseThrow(() -> new ResourceNotFoundException("Brand not found")));
        p.setName(r.name());
        p.setSlug(r.slug());
        p.setShortDescription(r.shortDescription());
        p.setDescription(r.description());
        p.setTaxRateBps(r.taxRateBps() == null ? 0 : r.taxRateBps());
        p.setTaxCode(r.taxCode());
        p.setReturnable(r.isReturnable() == null ? true : r.isReturnable());
        return ProductMapper.toResponse(products.save(p));
    }

    public ProductResponse update(UUID id, UpdateProductRequest r) {
        UUID sellerId = currentSellerId();
        Product p = products.findByPublicIdAndSellerId(id, sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.DRAFT && p.getStatus() != ProductStatus.INACTIVE)
            throw new BadRequestException("Only DRAFT or INACTIVE products can be edited");
        if (!p.getSlug().equals(r.slug()) && products.existsBySlug(r.slug()))
            throw new BadRequestException("Slug already exists");
        p.setCategory(categories.findByPublicId(r.categoryId()).orElseThrow(() -> new ResourceNotFoundException("Category not found")));
        p.setBrand(r.brandId() == null ? null : brands.findByPublicId(r.brandId()).orElseThrow(() -> new ResourceNotFoundException("Brand not found")));
        p.setName(r.name());
        p.setSlug(r.slug());
        p.setShortDescription(r.shortDescription());
        p.setDescription(r.description());
        p.setTaxRateBps(r.taxRateBps() == null ? 0 : r.taxRateBps());
        p.setTaxCode(r.taxCode());
        p.setReturnable(r.isReturnable() == null ? true : r.isReturnable());
        return ProductMapper.toResponse(p);
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID id) {
        return ProductMapper.toResponse(products.findByPublicId(id).orElseThrow(() -> new ResourceNotFoundException("Product not found")));
    }

    @Transactional(readOnly = true)
    public ProductResponse getOwn(UUID id) {
        UUID sellerId = currentSellerId();
        Product p = products.findByPublicIdAndSellerId(id, sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        return ProductMapper.toResponse(p);
    }

    @Transactional(readOnly = true)
    public ProductResponse getBySlug(String slug) {
        return ProductMapper.toResponse(products.findBySlug(slug).orElseThrow(() -> new ResourceNotFoundException("Product not found")));
    }

    @Transactional(readOnly = true)
    public com.slicko.catalog.dto.response.ProductDetailResponse getDetail(UUID id) {
        Product p = products.findByPublicId(id)
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        return toDetail(p);
    }

    @Transactional(readOnly = true)
    public com.slicko.catalog.dto.response.ProductDetailResponse getDetailBySlug(String slug) {
        Product p = products.findBySlug(slug)
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        return toDetail(p);
    }

    private com.slicko.catalog.dto.response.ProductDetailResponse toDetail(Product p) {
        var variantList = variants.findAllByProductIdOrderByIdAsc(p.getId()).stream().map(v ->
            new com.slicko.catalog.dto.response.ProductDetailResponse.VariantResponse(
                v.getPublicId(), v.getSku(), v.getVariantName(), v.getPricePaise(), v.getMrpPaise(),
                v.getCurrency(), v.getTaxRateBps(), v.getWeightGrams(), v.isDefaultVariant(), v.getStatus()
            )).toList();
        var imageList = images.findAllByProductIdOrderBySortOrderAscIdAsc(p.getId()).stream().map(img ->
            new com.slicko.catalog.dto.response.ProductDetailResponse.ImageResponse(
                img.getPublicId(), img.getObjectKey(), img.getAltText(), img.getSortOrder(), img.isPrimaryImage()
            )).toList();
        var attrList = attributeValues.findAllByProductIdOrderByIdAsc(p.getId()).stream().map(av ->
            new com.slicko.catalog.dto.response.ProductDetailResponse.AttributeResponse(
                av.getAttribute().getCode(), av.getAttribute().getName(),
                av.getAttribute().getDataType().name(), av.getValue()
            )).toList();
        return new com.slicko.catalog.dto.response.ProductDetailResponse(
            p.getPublicId(), p.getName(), p.getSlug(), p.getShortDescription(), p.getDescription(),
            p.getCategory() == null ? null : p.getCategory().getPublicId(),
            p.getBrand() == null ? null : p.getBrand().getPublicId(),
            p.getBrand() == null ? null : p.getBrand().getName(),
            p.getSellerId(), null, p.getStatus().name(),
            p.getMinPricePaise(), p.getMaxPricePaise(), p.getCurrency(), p.getTaxRateBps(),
            p.getTaxCode(), p.isReturnable(), variantList, imageList, attrList
        );
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> search(String q, int page, int size) {
        Pageable pg = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        return products.findByNameContainingIgnoreCaseAndStatus(
                q == null ? "" : q, ProductStatus.ACTIVE, pg).map(ProductMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ProductSummaryResponse> browse(
            java.util.UUID categoryId, java.util.UUID brandId, java.util.UUID sellerId,
            Long minPricePaise, Long maxPricePaise, String q, String sort,
            int page, int size) {

        org.springframework.data.jpa.domain.Specification<Product> spec =
            (root, query, cb) -> {
                var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
                predicates.add(cb.equal(root.get("status"), ProductStatus.ACTIVE));
                if (categoryId != null) {
                    predicates.add(cb.equal(root.get("category").get("publicId"), categoryId));
                }
                if (brandId != null) {
                    predicates.add(cb.equal(root.get("brand").get("publicId"), brandId));
                }
                if (sellerId != null) {
                    predicates.add(cb.equal(root.get("sellerId"), sellerId));
                }
                if (minPricePaise != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("minPricePaise"), minPricePaise));
                }
                if (maxPricePaise != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("minPricePaise"), maxPricePaise));
                }
                if (q != null && !q.isBlank()) {
                    String like = "%" + q.toLowerCase() + "%";
                    predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("description")), like)
                    ));
                }
                return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
            };

        org.springframework.data.domain.Sort srt = org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "createdAt");
        if ("price_asc".equals(sort)) srt = org.springframework.data.domain.Sort.by("minPricePaise").ascending();
        else if ("price_desc".equals(sort)) srt = org.springframework.data.domain.Sort.by("minPricePaise").descending();
        else if ("name_asc".equals(sort)) srt = org.springframework.data.domain.Sort.by("name").ascending();
        else if ("newest".equals(sort)) srt = org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "createdAt");

        org.springframework.data.domain.Pageable pg =
            org.springframework.data.domain.PageRequest.of(page, Math.min(size, 100), srt);

        return products.findAll(spec, pg).map(p -> {
            String imageKey = null;
            try {
                var imgs = images.findAllByProductIdOrderBySortOrderAscIdAsc(p.getId());
                for (var img : imgs) {
                    if (img.isPrimaryImage()) { imageKey = img.getObjectKey(); break; }
                }
                if (imageKey == null && !imgs.isEmpty()) imageKey = imgs.get(0).getObjectKey();
            } catch (Exception ignored) {}
            return ProductMapper.toSummary(p, imageKey);
        });
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> sellerProducts(UUID sellerId, int page, int size) {
        return products.findAllBySellerId(sellerId, PageRequest.of(page, Math.min(size, 100), Sort.by("createdAt").descending())).map(ProductMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> myProducts(int page, int size) {
        return sellerProducts(currentSellerId(), page, size);
    }

    public void submit(UUID id) {
        UUID sellerId = currentSellerId();
        Product p = products.findByPublicIdAndSellerId(id, sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.DRAFT && p.getStatus() != ProductStatus.REJECTED)
            throw new BadRequestException("Only DRAFT or REJECTED products can be submitted");
        if (variants.findAllByProductId(p.getId()).isEmpty())
            throw new BadRequestException("At least one variant is required before submission");
        String fromStatus = p.getStatus().name();
        p.setStatus(ProductStatus.PENDING_APPROVAL);
        p.setSubmittedAt(java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
        recordHistory(p, fromStatus, ProductStatus.PENDING_APPROVAL.name(), "SELLER");
    }

    public void deactivate(UUID id) {
        UUID sellerId = currentSellerId();
        Product p = products.findByPublicIdAndSellerId(id, sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        String fromStatus = p.getStatus().name();
        p.setStatus(ProductStatus.INACTIVE);
        recordHistory(p, fromStatus, ProductStatus.INACTIVE.name(), "SELLER");
    }

    /** Writes the audit row that CATALOG-API-044 reads. */
    private void recordHistory(Product p, String fromStatus, String toStatus, String actorRole) {
        java.util.UUID actor = null;
        try {
            actor = java.util.UUID.fromString(
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                    .getAuthentication().getName());
        } catch (Exception ignored) {
            // system actor
        }
        historyService.recordStatusChange(p, fromStatus, toStatus, actor, actorRole,
                null, null, null);
    }
}
