
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.Product;
import com.slicko.catalog.enums.ProductStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByPublicId(UUID id);

    Optional<Product> findByPublicIdAndSellerId(
        UUID publicId,
        UUID sellerId
    );

    boolean existsBySlug(String slug);

    Page<Product> findAllByStatus(
        ProductStatus status,
        Pageable pageable
    );

    Page<Product> findAllBySellerId(
        UUID sellerId,
        Pageable pageable
    );
}
