
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.Product;
import com.slicko.catalog.enums.ProductStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Product> {

    Optional<Product> findByPublicId(UUID id);

    Optional<Product> findBySlug(String slug);

    Optional<Product> findByPublicIdAndSellerId(
        UUID publicId,
        UUID sellerId
    );

    boolean existsBySlug(String slug);

    Page<Product> findAllByStatus(
        ProductStatus status,
        Pageable pageable
    );

    Page<Product> findByNameContainingIgnoreCase(
        String name,
        Pageable pageable
    );

    Page<Product> findByNameContainingIgnoreCaseAndStatus(
        String name,
        ProductStatus status,
        Pageable pageable
    );

    Page<Product> findAllBySellerId(
        UUID sellerId,
        Pageable pageable
    );

    List<Product> findAllBySellerIdAndStatus(
        UUID sellerId,
        ProductStatus status
    );
}
