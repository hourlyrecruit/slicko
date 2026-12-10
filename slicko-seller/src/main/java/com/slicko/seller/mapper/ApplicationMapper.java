package com.slicko.seller.mapper;

import com.slicko.seller.dto.response.ApplicationResponse;
import com.slicko.seller.entity.SellerApplication;

public final class ApplicationMapper {

    private ApplicationMapper() { }

    public static ApplicationResponse toResponse(SellerApplication app) {
        if (app == null) return null;
        return new ApplicationResponse(app.getPublicId(), app.getSeller().getPublicId(), app.getBusinessType(),
                app.getAnnualTurnoverPaise(), app.getCategoryFocus(), app.getStatus(), app.getSubmittedAt(),
                app.getReviewedAt(), app.getReviewedBy(), app.getRejectionReasonCode(), app.getRejectionReason());
    }
}
