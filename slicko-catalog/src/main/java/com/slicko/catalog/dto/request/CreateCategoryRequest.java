package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.*;

import java.util.UUID;

public record CreateCategoryRequest(@NotBlank @Size(min = 2, max = 80) String name,
                                    @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") @Size(max = 100) String slug,
                                    @Size(max = 500) String description, UUID parentId) {
}
