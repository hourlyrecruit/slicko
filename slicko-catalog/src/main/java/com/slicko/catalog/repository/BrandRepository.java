
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.Brand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BrandRepository extends JpaRepository<Brand, Long> {

    // Find brand using public UUID.
    Optional<Brand> findByPublicId(UUID publicId);

    // Check whether slug already exists.
    boolean existsBySlug(String slug);

    // Check whether brand name already exists (case-insensitive).
    boolean existsByNameIgnoreCase(String name);

    // Check duplicate slug while excluding the current brand.
    boolean existsBySlugAndIdNot(String slug, Long id);

    // Check duplicate brand name while excluding the current brand.
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    // Get all active brands ordered alphabetically.
    List<Brand> findAllByActiveTrueOrderByNameAsc();

    // Get all brands ordered alphabetically.
    List<Brand> findAllByOrderByNameAsc();

    // Find brand by slug.
    Optional<Brand> findBySlug(String slug);

    // Find active brand by public UUID.
    Optional<Brand> findByPublicIdAndActiveTrue(UUID publicId);
}
