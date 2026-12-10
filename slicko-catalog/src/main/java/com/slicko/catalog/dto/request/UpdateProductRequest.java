
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateProductRequest(

    @NotNull(message = "Category ID is required")
    UUID categoryId,

    UUID brandId,

    @NotBlank(message = "Product name is required")
    @Size(
        min = 2,
        max = 200,
        message = "Product name must contain between 2 and 200 characters"
    )
    String name,

    @NotBlank(message = "Product slug is required")
    @Size(
        max = 220,
        message = "Product slug must not exceed 220 characters"
    )
    @Pattern(
        regexp = "^[a-z0-9]+(-[a-z0-9]+)*$",
        message = "Slug must contain lowercase letters, numbers and single hyphens only"
    )
    String slug,

    @Size(
        max = 500,
        message = "Short description must not exceed 500 characters"
    )
    String shortDescription,

    @Size(
        max = 5000,
        message = "Description must not exceed 5000 characters"
    )
    String description,

    @Min(
        value = 0,
        message = "Tax rate cannot be negative"
    )
    @Max(
        value = 10000,
        message = "Tax rate cannot exceed 10000 basis points"
    )
    Integer taxRateBps,

    @Size(
        max = 20,
        message = "Tax code must not exceed 20 characters"
    )
    String taxCode,

    Boolean isReturnable

) {
}
