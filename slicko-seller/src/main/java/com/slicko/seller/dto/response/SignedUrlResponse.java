package com.slicko.seller.dto.response;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/** Short-lived URL for a reviewer to read one document. */
public record SignedUrlResponse(UUID documentId, URI url, Instant expiresAt) {
}
