package com.slicko.seller.dto.response;

import com.slicko.seller.enums.BusinessType;
import com.slicko.seller.enums.FulfilmentType;
import com.slicko.seller.enums.SellerStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Seller profile and current status (F-SELLER-03). */
public record SellerResponse(UUID sellerId, UUID authUserId, String businessName, String legalName,
                             BusinessType businessType, String contactEmail, String contactPhone,
                             String supportEmail, String gstin, String pan, AddressResponse address,
                             SellerStatus status, FulfilmentType fulfilmentType,
                             Instant approvedAt, UUID approvedBy, Instant suspendedAt,
                             String suspensionReasonCode, Instant deactivatedAt,
                             Instant createdAt, Instant updatedAt,
                             ApplicationResponse latestApplication, List<DocumentResponse> documents) {
}
