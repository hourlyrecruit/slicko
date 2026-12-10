
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ProductFilterRequest(

    UUID categoryId,

    UUID brandId,

    @Size(
        max = 100,
        message = "Search keyword must not exceed 100 characters"
    )
    String search,

    @Pattern(
        regexp = "^(newest|price_asc|price_desc|name_asc|name_desc|popular)$",
        message = "Invalid sort option"
    )
    String sort

) {
}
