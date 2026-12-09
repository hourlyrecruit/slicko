package com.slicko.seller.dto.response;

import com.slicko.seller.enums.DocumentStatus;
import com.slicko.seller.enums.DocumentType;
import java.time.Instant;
import java.util.UUID;

/** Document metadata. The storage key is never returned to a seller. */
public record DocumentResponse(UUID documentId, DocumentType documentType, String fileName,
                               String contentType, Long sizeBytes, DocumentStatus status,
                               Instant uploadedAt, Instant reviewedAt, String rejectionReason) {
}
