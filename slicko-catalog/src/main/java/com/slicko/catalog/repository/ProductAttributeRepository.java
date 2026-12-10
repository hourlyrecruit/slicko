
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.ProductAttribute;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductAttributeRepository
    extends JpaRepository<ProductAttribute, Long> {

    Optional<ProductAttribute> findByPublicId(UUID publicId);

    Optional<ProductAttribute> findByCode(String code);

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    List<ProductAttribute> findAllByOrderByNameAsc();

    List<ProductAttribute> findAllByCategoryIdOrderByNameAsc(Long categoryId);
}
