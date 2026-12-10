
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.CreateCategoryRequest;
import com.slicko.catalog.dto.response.CategoryResponse;
import com.slicko.catalog.entity.Category;
import com.slicko.catalog.exception.BadRequestException;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.mapper.CategoryMapper;
import com.slicko.catalog.repository.CategoryRepository;
import com.slicko.catalog.service.CategoryService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class CategoryServiceImpl implements CategoryService {

    private static final int MAX_CATEGORY_DEPTH = 3;

    private final CategoryRepository categoryRepository;

    public CategoryServiceImpl(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    public CategoryResponse create(CreateCategoryRequest request) {

        validateSlug(request.slug(), null);

        Category category = new Category();

        applyRequest(category, request);

        Category savedCategory = categoryRepository.save(category);

        return CategoryMapper.toResponse(savedCategory);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {

        return categoryRepository.findAllByActiveTrueOrderByNameAsc()
            .stream()
            .map(CategoryMapper::toResponse)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryResponse get(UUID categoryId) {

        Category category = findCategory(categoryId);

        return CategoryMapper.toResponse(category);
    }

    @Override
    public CategoryResponse update(
        UUID categoryId,
        CreateCategoryRequest request) {

        Category category = findCategory(categoryId);

        validateSlug(request.slug(), category.getId());

        applyRequest(category, request);

        Category updatedCategory = categoryRepository.save(category);

        // Recalculate the depth of all descendants.
        updateDescendantDepths(updatedCategory);

        return CategoryMapper.toResponse(updatedCategory);
    }

    @Override
    public void deactivate(UUID categoryId) {

        Category category = findCategory(categoryId);

        if (categoryRepository.existsByParentId(category.getId())) {
            throw new BadRequestException(
                "Cannot deactivate a category that has child categories"
            );
        }

        category.setActive(false);

        categoryRepository.save(category);
    }

    private Category findCategory(UUID categoryId) {

        return categoryRepository.findByPublicId(categoryId)
            .orElseThrow(() ->
                new ResourceNotFoundException(
                    "Category not found: " + categoryId
                )
            );
    }

    private void validateSlug(String slug, Long categoryId) {

        boolean slugExists = categoryId == null
            ? categoryRepository.existsBySlug(slug)
            : categoryRepository.existsBySlugAndIdNot(slug, categoryId);

        if (slugExists) {
            throw new BadRequestException(
                "Category slug already exists"
            );
        }
    }

    private void applyRequest(
        Category category,
        CreateCategoryRequest request) {

        category.setName(request.name().trim());
        category.setSlug(request.slug().trim());
        category.setDescription(request.description());

        if (request.parentId() == null) {

            validateSubtreeDepth(category, 1);

            category.setParent(null);
            category.setDepth(1);

            return;
        }

        Category parent = findCategory(request.parentId());

        if (!parent.isActive()) {
            throw new BadRequestException(
                "Cannot assign an inactive category as parent"
            );
        }

        validateNoCircularHierarchy(category, parent);

        int newDepth = parent.getDepth() + 1;

        validateSubtreeDepth(category, newDepth);

        category.setParent(parent);
        category.setDepth(newDepth);
    }

    private void validateNoCircularHierarchy(
        Category category,
        Category proposedParent) {

        if (category.getId() == null) {
            return;
        }

        Category current = proposedParent;

        while (current != null) {

            if (current.getId().equals(category.getId())) {
                throw new BadRequestException(
                    "Circular category hierarchy is not allowed"
                );
            }

            current = current.getParent();
        }
    }

    private void validateSubtreeDepth(
        Category category,
        int newDepth) {

        int subtreeHeight = calculateSubtreeHeight(category);

        if (newDepth + subtreeHeight - 1 > MAX_CATEGORY_DEPTH) {
            throw new BadRequestException(
                "Category hierarchy cannot exceed depth 3"
            );
        }
    }

    private int calculateSubtreeHeight(Category category) {

        if (category.getId() == null) {
            return 1;
        }

        List<Category> children =
            categoryRepository.findAllByParentIdOrderByNameAsc(
                category.getId()
            );

        int maximumChildHeight = 0;

        for (Category child : children) {

            int childHeight = calculateSubtreeHeight(child);

            maximumChildHeight = Math.max(
                maximumChildHeight,
                childHeight
            );
        }

        return 1 + maximumChildHeight;
    }

    private void updateDescendantDepths(Category parent) {

        List<Category> children =
            categoryRepository.findAllByParentIdOrderByNameAsc(
                parent.getId()
            );

        for (Category child : children) {

            child.setDepth(parent.getDepth() + 1);

            categoryRepository.save(child);

            updateDescendantDepths(child);
        }
    }
}
