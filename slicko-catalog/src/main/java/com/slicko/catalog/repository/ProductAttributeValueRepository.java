
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.ProductAttributeValue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductAttributeValueRepository
    extends JpaRepository<ProductAttributeValue, Long> {

    List<ProductAttributeValue> findAllByProductIdOrderByIdAsc(Long productId);

    Optional<ProductAttributeValue> findByPublicId(UUID publicId);

    Optional<ProductAttributeValue> findByProductIdAndAttributeId(
        Long productId,
        Long attributeId
    );

    boolean existsByProductIdAndAttributeId(
        Long productId,
        Long attributeId
    );

    void deleteAllByProductId(Long productId);
}
