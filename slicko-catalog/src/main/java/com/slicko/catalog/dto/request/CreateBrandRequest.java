
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateBrandRequest(

    @NotBlank(message = "Brand name is required")
    @Size(
        min = 2,
        max = 80,
        message = "Brand name must contain between 2 and 80 characters"
    )
    String name,

    @NotBlank(message = "Brand slug is required")
    @Size(
        max = 120,
        message = "Brand slug must not exceed 120 characters"
    )
    @Pattern(
        regexp = "^[a-z0-9]+(-[a-z0-9]+)*$",
        message = "Slug must contain lowercase letters, numbers and single hyphens only"
    )
    String slug,

    @Size(
        max = 500,
        message = "Description must not exceed 500 characters"
    )
    String description,

    @Size(
        max = 512,
        message = "Logo key must not exceed 512 characters"
    )
    String logoKey

) {
}
