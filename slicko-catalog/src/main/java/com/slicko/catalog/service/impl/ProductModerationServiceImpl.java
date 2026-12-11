package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.response.ProductResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.mapper.ProductMapper;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.service.ProductModerationHistoryService;
import com.slicko.catalog.service.ProductModerationService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional
public class ProductModerationServiceImpl implements ProductModerationService {

    private final ProductRepository productRepository;
    private final ProductModerationHistoryService historyService;

    public ProductModerationServiceImpl(ProductRepository productRepository,
                                        ProductModerationHistoryService historyService) {
        this.productRepository = productRepository;
        this.historyService = historyService;
    }

    @Override
    public Page<ProductResponse> queue(int page, int size) {
        Pageable pg = PageRequest.of(page, Math.min(size, 100));
        return productRepository.findAllByStatus(ProductStatus.PENDING_APPROVAL, pg)
                .map(ProductMapper::toResponse);
    }

    @Override
    public ProductResponse approve(UUID productId, String note) {
        Product p = productRepository.findByPublicId(productId)
                .orElseThrow(() -> new com.slicko.catalog.exception.ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.PENDING_APPROVAL)
            throw new com.slicko.catalog.exception.BadRequestException("Product is not pending approval");
        String fromStatus = p.getStatus().name();
        p.setStatus(ProductStatus.ACTIVE);
        historyService.recordStatusChange(p, fromStatus, ProductStatus.ACTIVE.name(),
                actorAuthUserId(), "ADMIN", null, note, null);
        java.time.OffsetDateTime now = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC);
        p.setApprovedAt(now);
        p.setPublishedAt(now);
        try {
            p.setApprovedBy(java.util.UUID.fromString(
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication().getName()));
        } catch (Exception ignored) {
        }
        productRepository.save(p);
        return ProductMapper.toResponse(p);
    }

    @Override
    public ProductResponse reject(UUID productId, String reasonCode, String reason) {
        Product p = productRepository.findByPublicId(productId)
                .orElseThrow(() -> new com.slicko.catalog.exception.ResourceNotFoundException("Product not found"));
        if (p.getStatus() != ProductStatus.PENDING_APPROVAL)
            throw new com.slicko.catalog.exception.BadRequestException("Product is not pending approval");
        String fromStatus = p.getStatus().name();
        p.setStatus(ProductStatus.REJECTED);
        historyService.recordStatusChange(p, fromStatus, ProductStatus.REJECTED.name(),
                actorAuthUserId(), "ADMIN", reasonCode, reason, null);
        try {
            p.setRejectionReasonCode(com.slicko.catalog.enums.ModerationReasonCode.valueOf(reasonCode));
        } catch (Exception ignored) {
        }
        p.setRejectionReason(reason);
        productRepository.save(p);
        return ProductMapper.toResponse(p);
    }

    @Override
    public ProductResponse deactivate(UUID productId, String reason) {
        Product p = productRepository.findByPublicId(productId)
                .orElseThrow(() -> new com.slicko.catalog.exception.ResourceNotFoundException("Product not found"));
        String fromStatus = p.getStatus().name();
        p.setStatus(ProductStatus.INACTIVE);
        historyService.recordStatusChange(p, fromStatus, ProductStatus.INACTIVE.name(),
                actorAuthUserId(), "ADMIN", null, reason, null);
        productRepository.save(p);
        return ProductMapper.toResponse(p);
    }

    /** Actor user id from the security context; null when it is not a UUID. */
    private java.util.UUID actorAuthUserId() {
        try {
            return java.util.UUID.fromString(
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                    .getAuthentication().getName());
        } catch (Exception ignored) {
            return null;
        }
    }
}
