package com.slicko.seller.service;

import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.NotFoundException;
import com.slicko.seller.dto.request.DocumentRequest;
import com.slicko.seller.dto.request.DocumentReviewRequest;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SignedUrlResponse;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.entity.SellerDocument;
import com.slicko.seller.enums.ApplicationStatus;
import com.slicko.seller.enums.DocumentStatus;
import com.slicko.seller.mapper.DocumentMapper;
import com.slicko.seller.repository.SellerApplicationRepository;
import com.slicko.seller.repository.SellerDocumentRepository;
import com.slicko.seller.util.Actors;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Document metadata handling (F-SELLER-02) and admin document review. */
@Service
public class DocumentService {

    private final SellerDocumentRepository documentRepository;
    private final SellerApplicationRepository applicationRepository;
    private final SellerLookup sellerLookup;
    private final String documentsBaseUrl;
    private final Duration signedUrlTtl;

    public DocumentService(SellerDocumentRepository documentRepository,
                           SellerApplicationRepository applicationRepository,
                           SellerLookup sellerLookup,
                           @Value("${slicko.storage.documents-base-url:}") String documentsBaseUrl,
                           @Value("${slicko.storage.signed-url-ttl-seconds:900}") long signedUrlTtlSeconds) {
        this.documentRepository = documentRepository;
        this.applicationRepository = applicationRepository;
        this.sellerLookup = sellerLookup;
        this.documentsBaseUrl = documentsBaseUrl;
        this.signedUrlTtl = Duration.ofSeconds(signedUrlTtlSeconds);
    }

    @Transactional
    public DocumentResponse add(UUID authUserId, DocumentRequest request) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        if (documentRepository.countBySellerId(seller.getId()) >= ApplicationService.MAX_DOCUMENTS) {
            throw new BusinessRuleException("DOCUMENT_LIMIT_REACHED: at most "
                    + ApplicationService.MAX_DOCUMENTS + " documents per seller");
        }
        ApplicationService.requireSupported(request.contentType(), request.sizeBytes());

        SellerDocument document = new SellerDocument();
        document.setSeller(seller);
        applicationRepository.findFirstBySellerIdAndStatusOrderBySubmittedAtDesc(
                        seller.getId(), ApplicationStatus.PENDING_APPROVAL)
                .ifPresent(document::setApplication);
        document.setDocumentType(request.documentType());
        document.setStorageKey(request.storageKey());
        document.setFileName(request.fileName());
        document.setContentType(request.contentType());
        document.setSizeBytes(request.sizeBytes());
        document.setStatus(DocumentStatus.PENDING);
        return DocumentMapper.toResponse(documentRepository.save(document));
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listOwn(UUID authUserId) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        return documentRepository.findBySellerIdOrderByUploadedAtDesc(seller.getId()).stream()
                .map(DocumentMapper::toResponse).toList();
    }

    @Transactional
    public void remove(UUID authUserId, UUID documentPublicId) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        SellerDocument document = documentRepository.findByPublicIdAndSellerId(documentPublicId, seller.getId())
                .orElseThrow(() -> new NotFoundException("DOCUMENT_NOT_FOUND: no such document for this seller"));
        if (document.getStatus() != DocumentStatus.PENDING) {
            throw new ConflictException(
                    "ADMIN_ACTION_REQUIRED: a reviewed document can only be removed by an admin");
        }
        documentRepository.delete(document);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listForSeller(UUID sellerPublicId) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        return documentRepository.findBySellerIdOrderByUploadedAtDesc(seller.getId()).stream()
                .map(DocumentMapper::toResponse).toList();
    }

    @Transactional
    public DocumentResponse review(UUID sellerPublicId, UUID documentPublicId, Actors actor,
                                   DocumentReviewRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        if (request.status() == DocumentStatus.PENDING) {
            throw new BusinessRuleException("VALIDATION_ERROR: review status must be VERIFIED or REJECTED");
        }
        if (request.status() == DocumentStatus.REJECTED
                && (request.rejectionReason() == null || request.rejectionReason().isBlank())) {
            throw new BusinessRuleException("VALIDATION_ERROR: rejectionReason is required when rejecting");
        }
        SellerDocument document = documentRepository.findByPublicIdAndSellerId(documentPublicId, seller.getId())
                .orElseThrow(() -> new NotFoundException("DOCUMENT_NOT_FOUND: no such document for this seller"));

        document.setStatus(request.status());
        document.setReviewedBy(actor == null ? null : actor.authUserId());
        document.setReviewedAt(Instant.now());
        document.setRejectionReason(request.status() == DocumentStatus.REJECTED
                ? request.rejectionReason() : null);
        return DocumentMapper.toResponse(documentRepository.save(document));
    }

    /** Short-lived read URL for a reviewer. The storage key is never exposed to a seller. */
    @Transactional(readOnly = true)
    public SignedUrlResponse signedUrl(UUID sellerPublicId, UUID documentPublicId) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        SellerDocument document = documentRepository.findByPublicIdAndSellerId(documentPublicId, seller.getId())
                .orElseThrow(() -> new NotFoundException("DOCUMENT_NOT_FOUND: no such document for this seller"));
        if (documentsBaseUrl == null || documentsBaseUrl.isBlank()) {
            throw new BusinessRuleException(
                    "SIGNED_URL_UNAVAILABLE: object storage is not configured for this environment");
        }
        String base = documentsBaseUrl.endsWith("/") ? documentsBaseUrl : documentsBaseUrl + "/";
        URI url = URI.create(base + document.getStorageKey());
        return new SignedUrlResponse(document.getPublicId(), url, Instant.now().plus(signedUrlTtl));
    }

    /** True when the seller has at least one of the documents an approval needs. */
    @Transactional(readOnly = true)
    public boolean hasRequiredDocument(Long sellerId) {
        return documentRepository.findBySellerIdOrderByUploadedAtDesc(sellerId).stream()
                .anyMatch(doc -> ApplicationService.REQUIRED_TYPES.contains(doc.getDocumentType()));
    }
}
