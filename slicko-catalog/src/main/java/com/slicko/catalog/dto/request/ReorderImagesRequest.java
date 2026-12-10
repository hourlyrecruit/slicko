package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;

public record ReorderImagesRequest(
        @NotEmpty(message = "imageIds must not be empty")
        List<UUID> imageIds
) {
}
