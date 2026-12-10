
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.response.ProductModerationHistoryResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductModerationHistory;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.repository.ProductModerationHistoryRepository;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.service.ProductModerationHistoryService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ProductModerationHistoryServiceImpl
    implements ProductModerationHistoryService {

    private final ProductModerationHistoryRepository historyRepository;
    private final ProductRepository productRepository;

    public ProductModerationHistoryServiceImpl(
        ProductModerationHistoryRepository historyRepository,
        ProductRepository productRepository) {

        this.historyRepository = historyRepository;
        this.productRepository = productRepository;
    }

    @Override
    public void recordStatusChange(
        Product product,
        String fromStatus,
        String toStatus,
        UUID actorAuthUserId,
        String actorRole,
        String reasonCode,
        String reason,
        String correlationId) {

        if (product == null) {
            throw new IllegalArgumentException("Product is required");
        }

        if (toStatus == null || toStatus.isBlank()) {
            throw new IllegalArgumentException("Target status is required");
        }

        validateLength(actorRole, 20, "Actor role");
        validateLength(reasonCode, 40, "Reason code");
        validateLength(reason, 500, "Reason");
        validateLength(correlationId, 64, "Correlation ID");

        ProductModerationHistory history =
            new ProductModerationHistory();

        history.setProduct(product);
        history.setFromStatus(fromStatus);
        history.setToStatus(toStatus);
        history.setActorAuthUserId(actorAuthUserId);
        history.setActorRole(actorRole);
        history.setReasonCode(reasonCode);
        history.setReason(reason);
        history.setCorrelationId(correlationId);

        historyRepository.save(history);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductModerationHistoryResponse> getByProduct(
        UUID productId) {

        Product product = productRepository.findByPublicId(productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product not found: " + productId
            ));

        return historyRepository
            .findAllByProductIdOrderByOccurredAtDescIdDesc(
                product.getId()
            )
            .stream()
            .map(this::toResponse)
            .toList();
    }

    private ProductModerationHistoryResponse toResponse(
        ProductModerationHistory history) {

        return new ProductModerationHistoryResponse(
            history.getId(),
            history.getProduct().getPublicId(),
            history.getFromStatus(),
            history.getToStatus(),
            history.getActorAuthUserId(),
            history.getActorRole(),
            history.getReasonCode(),
            history.getReason(),
            history.getOccurredAt(),
            history.getCorrelationId()
        );
    }

    private void validateLength(
        String value,
        int maxLength,
        String fieldName) {

        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException(
                fieldName + " cannot exceed " + maxLength + " characters"
            );
        }
    }
}
