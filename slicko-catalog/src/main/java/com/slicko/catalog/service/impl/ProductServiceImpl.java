package com.slicko.catalog.service.impl;

import com.slicko.catalog.service.*;
import com.slicko.catalog.repository.*;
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

    public ProductServiceImpl(ProductRepository p, CategoryRepository c, BrandRepository b, ProductVariantRepository v) {
        products = p;
        categories = c;
        brands = b;
        variants = v;
    }

    public ProductResponse create(CreateProductRequest r) {
        if (products.existsBySlug(r.slug())) throw new BadRequestException("Product slug already exists");
        Product p = new Product();
        p.setSellerId(r.sellerId());
        p.setCategory(categories.findByPublicId(r.categoryId()).orElseThrow(() -> new ResourceNotFoundException("Category not found")));
        if (!p.getCategory().isActive()) throw new BadRequestException("Category is inactive");
        if (r.brandId() != null)
            p.setBrand(brands.findByPublicId(r.brandId()).orElseThrow(() -> new ResourceNotFoundException("Brand not found")));
        p.setName(r.name());
        p.setSlug(r.slug());
        p.setDescription(r.description());
        p.setTaxRateBps(r.taxRateBps() == null ? 0 : r.taxRateBps());
        p.setTaxCode(r.taxCode());
        return ProductMapper.toResponse(products.save(p));
    }

    public ProductResponse update(UUID id, UpdateProductRequest r) {
        Product p = products.findByPublicId(id).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.DRAFT && p.getStatus() != ProductStatus.INACTIVE)
            throw new BadRequestException("Only DRAFT or INACTIVE products can be edited");
        if (!p.getSlug().equals(r.slug()) && products.existsBySlug(r.slug()))
            throw new BadRequestException("Slug already exists");
        p.setCategory(categories.findByPublicId(r.categoryId()).orElseThrow(() -> new ResourceNotFoundException("Category not found")));
        p.setBrand(r.brandId() == null ? null : brands.findByPublicId(r.brandId()).orElseThrow(() -> new ResourceNotFoundException("Brand not found")));
        p.setName(r.name());
        p.setSlug(r.slug());
        p.setDescription(r.description());
        p.setTaxRateBps(r.taxRateBps() == null ? 0 : r.taxRateBps());
        p.setTaxCode(r.taxCode());
        return ProductMapper.toResponse(p);
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID id) {
        return ProductMapper.toResponse(products.findByPublicId(id).orElseThrow(() -> new ResourceNotFoundException("Product not found")));
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> browse(int page, int size, String search) {
        Pageable pg = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        return products.findAllByStatus(ProductStatus.ACTIVE, pg).map(ProductMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> sellerProducts(UUID sellerId, int page, int size) {
        return products.findAllBySellerId(sellerId, PageRequest.of(page, Math.min(size, 100), Sort.by("createdAt").descending())).map(ProductMapper::toResponse);
    }

    public void submit(UUID id) {
        Product p = products.findByPublicId(id).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.DRAFT) throw new BadRequestException("Only DRAFT products can be submitted");
        if (variants.findAllByProductId(p.getId()).isEmpty())
            throw new BadRequestException("At least one variant is required before submission");
        p.setStatus(ProductStatus.PENDING_APPROVAL);
    }
}
