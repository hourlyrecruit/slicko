package com.slicko.seller.mapper;

import com.slicko.seller.dto.response.AddressResponse;
import com.slicko.seller.dto.response.ApplicationResponse;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SellerResponse;
import com.slicko.seller.entity.Seller;
import java.util.List;

public final class SellerMapper {

    private SellerMapper() { }

    public static SellerResponse toResponse(Seller s, ApplicationResponse latestApplication,
                                            List<DocumentResponse> documents) {
        return new SellerResponse(s.getPublicId(), s.getAuthUserId(), s.getBusinessName(), s.getLegalName(),
                s.getBusinessType(), s.getContactEmail(), s.getContactPhone(), s.getSupportEmail(),
                s.getGstin(), s.getPan(), toAddress(s), s.getStatus(), s.getFulfilmentType(),
                s.getApprovedAt(), s.getApprovedBy(), s.getSuspendedAt(), s.getSuspensionReasonCode(),
                s.getDeactivatedAt(), s.getCreatedAt(), s.getUpdatedAt(),
                latestApplication, documents == null ? List.of() : documents);
    }

    public static AddressResponse toAddress(Seller s) {
        return new AddressResponse(s.getAddressLine1(), s.getAddressLine2(), s.getCity(), s.getState(),
                s.getPostalCode(), s.getCountryCode());
    }
}
