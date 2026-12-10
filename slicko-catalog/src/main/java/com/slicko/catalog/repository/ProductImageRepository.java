
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.ProductImage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductImageRepository
    extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findAllByProductIdOrderBySortOrderAscIdAsc(
        Long productId
    );

    Optional<ProductImage> findByPublicIdAndProductId(
        UUID publicId,
        Long productId
    );

    long countByProductId(Long productId);

    boolean existsByProductIdAndPrimaryImageTrue(Long productId);
}
