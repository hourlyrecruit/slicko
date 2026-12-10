package com.slicko.seller.mapper;

import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.entity.SellerDocument;

public final class DocumentMapper {

    private DocumentMapper() { }

    public static DocumentResponse toResponse(SellerDocument doc) {
        return new DocumentResponse(doc.getPublicId(), doc.getDocumentType(), doc.getFileName(),
                doc.getContentType(), doc.getSizeBytes(), doc.getStatus(), doc.getUploadedAt(),
                doc.getReviewedAt(), doc.getRejectionReason());
    }
}
