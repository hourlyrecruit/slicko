
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.ProductVariant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductVariantRepository
    extends JpaRepository<ProductVariant, Long> {

    Optional<ProductVariant> findByPublicId(UUID publicId);

    Optional<ProductVariant> findBySku(String sku);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    List<ProductVariant> findAllByProductIdOrderByIdAsc(Long productId);

    List<ProductVariant> findAllByProductId(Long productId);

    List<ProductVariant> findAllByProductIdAndStatusOrderByIdAsc(
        Long productId,
        String status
    );

    Optional<ProductVariant> findByPublicIdAndProductId(
        UUID publicId,
        Long productId
    );

    Optional<ProductVariant> findByProductIdAndDefaultVariantTrue(
        Long productId
    );

    boolean existsByProductId(Long productId);

    long countByProductIdAndStatus(Long productId, String status);
}
