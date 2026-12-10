
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findByPublicId(UUID publicId);

    Optional<Category> findBySlug(String slug);



    boolean existsBySlug(String slug);

    List<Category> findAllByActiveTrueOrderByNameAsc();

    List<Category> findAllByParentIsNullAndActiveTrueOrderByNameAsc();

    List<Category> findAllByParentIdAndActiveTrueOrderByNameAsc(Long parentId);

    List<Category> findAllByParentIdOrderByNameAsc(Long parentId);

    boolean existsBySlugAndIdNot(String slug, Long id);

    boolean existsByParentId(Long parentId);
}
