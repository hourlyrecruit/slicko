
package com.slicko.catalog.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * Response DTO for complete product details.
 *
 * Includes product information, available variants
 * and product images.
 */
public record ProductDetailsResponse(

    ProductResponse product,

    List<VariantResponse> variants,

    List<ImageResponse> images

) {

    /**
     * Product variant information.
     */
    public record VariantResponse(

        UUID variantId,

        String sku,

        String variantName,

        Long pricePaise,

        Long mrpPaise,

        String currency,

        boolean defaultVariant

    ) {
    }

    /**
     * Product image information.
     */
    public record ImageResponse(

        UUID imageId,

        String objectKey,

        String altText,

        Integer sortOrder,

        boolean primaryImage

    ) {
    }
}
