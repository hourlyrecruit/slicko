package com.slicko.seller.dto.response;

import com.slicko.seller.enums.ApplicationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Result of a successful application (201). */
public record SubmitApplicationResponse(UUID sellerId, UUID applicationId, ApplicationStatus status,
                                        Instant submittedAt, List<DocumentResponse> documents) {
}
