package com.slicko.seller.dto.response;

import com.slicko.seller.enums.ApplicationStatus;
import com.slicko.seller.enums.BusinessType;
import com.slicko.seller.enums.RejectionReasonCode;
import java.time.Instant;
import java.util.UUID;

/** One application with its decision metadata. */
public record ApplicationResponse(UUID applicationId, UUID sellerId, BusinessType businessType,
                                  Long annualTurnoverPaise, String categoryFocus,
                                  ApplicationStatus status, Instant submittedAt, Instant reviewedAt,
                                  UUID reviewedBy, RejectionReasonCode rejectionReasonCode,
                                  String rejectionReason) {
}
