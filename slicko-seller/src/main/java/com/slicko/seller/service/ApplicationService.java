package com.slicko.seller.service;

import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.NotFoundException;
import com.slicko.seller.dto.request.AddressRequest;
import com.slicko.seller.dto.request.DocumentRequest;
import com.slicko.seller.dto.request.SubmitApplicationRequest;
import com.slicko.seller.dto.response.ApplicationResponse;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SubmitApplicationResponse;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.entity.SellerDocument;
import com.slicko.seller.enums.ApplicationStatus;
import com.slicko.seller.enums.DocumentStatus;
import com.slicko.seller.enums.DocumentType;
import com.slicko.seller.enums.SellerStatus;
import com.slicko.seller.mapper.ApplicationMapper;
import com.slicko.seller.mapper.DocumentMapper;
import com.slicko.seller.messaging.producer.SellerEventPublisher;
import com.slicko.seller.repository.SellerApplicationRepository;
import com.slicko.seller.repository.SellerDocumentRepository;
import com.slicko.seller.repository.SellerRepository;
import com.slicko.seller.util.Actors;
import com.slicko.seller.util.GstinValidator;
import com.slicko.seller.util.PanValidator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Application intake and withdrawal (F-SELLER-01, F-SELLER-05). */
@Service
public class ApplicationService {

    static final int MAX_DOCUMENTS = 10;
    static final long MAX_DOCUMENT_BYTES = 10L * 1024 * 1024;
    static final Set<String> ALLOWED_CONTENT_TYPES =
            Set.of("application/pdf", "image/jpeg", "image/png");
    static final Set<DocumentType> REQUIRED_TYPES =
            Set.of(DocumentType.GST_CERTIFICATE, DocumentType.PAN_CARD);

    private final SellerRepository sellerRepository;
    private final SellerApplicationRepository applicationRepository;
    private final SellerDocumentRepository documentRepository;
    private final SellerEventPublisher eventPublisher;
    private final StatusHistoryRecorder historyRecorder;
    private final SellerLookup sellerLookup;

    public ApplicationService(SellerRepository sellerRepository,
                              SellerApplicationRepository applicationRepository,
                              SellerDocumentRepository documentRepository,
                              SellerEventPublisher eventPublisher,
                              StatusHistoryRecorder historyRecorder,
                              SellerLookup sellerLookup) {
        this.sellerRepository = sellerRepository;
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.eventPublisher = eventPublisher;
        this.historyRecorder = historyRecorder;
        this.sellerLookup = sellerLookup;
    }

    @Transactional
    public SubmitApplicationResponse apply(UUID authUserId, SubmitApplicationRequest request) {
        String gstin = normalizeUpper(request.gstin());
        String pan = normalizeUpper(request.pan());
        requireValidTaxIds(gstin, pan);

        List<DocumentRequest> documents = request.documents() == null ? List.of() : request.documents();
        requireValidDocuments(documents);

        Seller seller = sellerLookup.findOptionalByAuthUser(authUserId).orElse(null);
        if (seller != null) {
            if (seller.getStatus() == SellerStatus.APPROVED || seller.getStatus() == SellerStatus.SUSPENDED) {
                throw new ConflictException("ALREADY_A_SELLER: this user already has an approved seller account");
            }
            if (seller.getStatus() == SellerStatus.DEACTIVATED) {
                throw new ConflictException("ALREADY_A_SELLER: this seller account is deactivated");
            }
            if (applicationRepository.existsBySellerIdAndStatus(seller.getId(), ApplicationStatus.PENDING_APPROVAL)) {
                throw new ConflictException("APPLICATION_ALREADY_PENDING: an application is already under review");
            }
        } else {
            seller = new Seller();
            seller.setAuthUserId(authUserId);
        }

        SellerStatus previousStatus = seller.getStatus();
        applyBusinessDetails(seller, request, gstin, pan);
        seller.setStatus(SellerStatus.PENDING_APPROVAL);
        sellerRepository.save(seller);

        SellerApplication application = new SellerApplication();
        application.setSeller(seller);
        application.setApplicantAuthUserId(authUserId);
        application.setBusinessName(request.businessName().trim());
        application.setBusinessType(request.businessType());
        application.setGstin(gstin);
        application.setPan(pan);
        application.setAnnualTurnoverPaise(request.annualTurnoverPaise());
        application.setCategoryFocus(trimToNull(request.categoryFocus()));
        application.setStatus(ApplicationStatus.PENDING_APPROVAL);
        applicationRepository.save(application);

        List<SellerDocument> saved = new ArrayList<>();
        for (DocumentRequest doc : documents) {
            SellerDocument entity = new SellerDocument();
            entity.setSeller(seller);
            entity.setApplication(application);
            entity.setDocumentType(doc.documentType());
            entity.setStorageKey(doc.storageKey());
            entity.setFileName(doc.fileName());
            entity.setContentType(doc.contentType());
            entity.setSizeBytes(doc.sizeBytes());
            entity.setStatus(DocumentStatus.PENDING);
            saved.add(documentRepository.save(entity));
        }

        historyRecorder.record(seller, previousStatus, SellerStatus.PENDING_APPROVAL, null,
                "Application submitted", new Actors(authUserId, "CUSTOMER"));
        eventPublisher.applicationSubmitted(seller, application);

        List<DocumentResponse> documentResponses = saved.stream().map(DocumentMapper::toResponse).toList();
        return new SubmitApplicationResponse(seller.getPublicId(), application.getPublicId(),
                application.getStatus(), application.getSubmittedAt(), documentResponses);
    }

    @Transactional
    public ApplicationResponse withdraw(UUID authUserId) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        SellerApplication application = applicationRepository
                .findFirstBySellerIdAndStatusOrderBySubmittedAtDesc(seller.getId(), ApplicationStatus.PENDING_APPROVAL)
                .orElseThrow(() -> new NotFoundException(
                        "APPLICATION_ALREADY_DECIDED: there is no pending application to withdraw"));

        application.setStatus(ApplicationStatus.WITHDRAWN);
        application.setReviewedAt(Instant.now());
        application.setReviewedBy(authUserId);
        applicationRepository.save(application);

        // State model s10.1: withdrawal moves the seller to REJECTED so that a corrected
        // application may be submitted again (REJECTED -> PENDING_APPROVAL).
        SellerStatus previous = seller.getStatus();
        seller.setStatus(SellerStatus.REJECTED);
        sellerRepository.save(seller);
        historyRecorder.record(seller, previous, SellerStatus.REJECTED, "WITHDRAWN",
                "Application withdrawn by the applicant", new Actors(authUserId, "CUSTOMER"));

        return ApplicationMapper.toResponse(application);
    }

    static void applyBusinessDetails(Seller seller, SubmitApplicationRequest request, String gstin, String pan) {
        seller.setBusinessName(request.businessName().trim());
        seller.setLegalName(trimToNull(request.legalName()));
        seller.setBusinessType(request.businessType());
        seller.setContactEmail(request.contactEmail().trim().toLowerCase());
        seller.setContactPhone(request.contactPhone().trim());
        seller.setSupportEmail(trimToNull(request.supportEmail()));
        seller.setGstin(gstin);
        seller.setPan(pan);
        AddressRequest address = request.address();
        if (address != null) {
            seller.setAddressLine1(trimToNull(address.line1()));
            seller.setAddressLine2(trimToNull(address.line2()));
            seller.setCity(trimToNull(address.city()));
            seller.setState(trimToNull(address.state()));
            seller.setPostalCode(trimToNull(address.postalCode()));
            seller.setCountryCode(address.countryCode() == null ? "IN" : address.countryCode());
        }
    }

    static void requireValidTaxIds(String gstin, String pan) {
        if (gstin != null && !GstinValidator.isValid(gstin)) {
            throw new BusinessRuleException("VALIDATION_ERROR: gstin must be a valid 15-character GSTIN");
        }
        if (pan != null && !PanValidator.isValid(pan)) {
            throw new BusinessRuleException("VALIDATION_ERROR: pan must be a valid 10-character PAN");
        }
    }

    static void requireValidDocuments(List<DocumentRequest> documents) {
        if (documents.size() > MAX_DOCUMENTS) {
            throw new BusinessRuleException("DOCUMENT_LIMIT_REACHED: at most " + MAX_DOCUMENTS + " documents");
        }
        for (DocumentRequest doc : documents) {
            requireSupported(doc.contentType(), doc.sizeBytes());
        }
        boolean hasRequired = documents.stream().anyMatch(doc -> REQUIRED_TYPES.contains(doc.documentType()));
        if (!hasRequired) {
            throw new BusinessRuleException(
                    "REQUIRED_DOCUMENT_MISSING: attach a GST_CERTIFICATE or a PAN_CARD");
        }
    }

    static void requireSupported(String contentType, Long sizeBytes) {
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new BusinessRuleException(
                    "UNSUPPORTED_DOCUMENT: content type must be application/pdf, image/jpeg or image/png");
        }
        if (sizeBytes == null || sizeBytes <= 0 || sizeBytes > MAX_DOCUMENT_BYTES) {
            throw new BusinessRuleException("UNSUPPORTED_DOCUMENT: file size must be 1 byte to 10 MB");
        }
    }

    static String normalizeUpper(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toUpperCase();
    }

    static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
