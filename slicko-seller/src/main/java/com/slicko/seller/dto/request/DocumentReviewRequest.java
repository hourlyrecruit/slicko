package com.slicko.seller.dto.request;

import com.slicko.seller.enums.DocumentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of PUT /api/v1/admin/sellers/{sellerId}/documents/{documentId}/review. */
public record DocumentReviewRequest(
        @NotNull DocumentStatus status,
        @Size(max = 300) String rejectionReason) {
}
