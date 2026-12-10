package com.slicko.seller.service;

import com.slicko.seller.dto.request.AddressRequest;
import com.slicko.seller.dto.request.UpdateSellerRequest;
import com.slicko.seller.dto.response.ApplicationResponse;
import com.slicko.seller.dto.response.DocumentResponse;
import com.slicko.seller.dto.response.SellerResponse;
import com.slicko.seller.dto.response.StatusHistoryResponse;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.enums.ApplicationStatus;
import com.slicko.seller.enums.SellerStatus;
import com.slicko.seller.mapper.ApplicationMapper;
import com.slicko.seller.mapper.DocumentMapper;
import com.slicko.seller.mapper.SellerMapper;
import com.slicko.seller.messaging.producer.SellerEventPublisher;
import com.slicko.seller.repository.SellerApplicationRepository;
import com.slicko.seller.repository.SellerDocumentRepository;
import com.slicko.seller.repository.SellerRepository;
import com.slicko.seller.repository.SellerStatusHistoryRepository;
import com.slicko.seller.util.Actors;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profile reads and writes, admin listing and history (F-SELLER-03, F-SELLER-04, F-SELLER-12). */
@Service
public class SellerQueryService {

    /** Sort allowlist from the service document s6.7. */
    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "businessName", "status", "approvedAt");

    private final SellerRepository sellerRepository;
    private final SellerApplicationRepository applicationRepository;
    private final SellerDocumentRepository documentRepository;
    private final SellerStatusHistoryRepository historyRepository;
    private final SellerLookup sellerLookup;
    private final StatusHistoryRecorder historyRecorder;
    private final SellerEventPublisher eventPublisher;

    public SellerQueryService(SellerRepository sellerRepository,
                              SellerApplicationRepository applicationRepository,
                              SellerDocumentRepository documentRepository,
                              SellerStatusHistoryRepository historyRepository,
                              SellerLookup sellerLookup,
                              StatusHistoryRecorder historyRecorder,
                              SellerEventPublisher eventPublisher) {
        this.sellerRepository = sellerRepository;
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.historyRepository = historyRepository;
        this.sellerLookup = sellerLookup;
        this.historyRecorder = historyRecorder;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public SellerResponse ownProfile(UUID authUserId) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        return toDetail(seller);
    }

    @Transactional
    public SellerResponse updateOwnProfile(UUID authUserId, UpdateSellerRequest request) {
        Seller seller = sellerLookup.requireByAuthUser(authUserId);
        if (seller.getStatus() != SellerStatus.APPROVED && seller.getStatus() != SellerStatus.PENDING_APPROVAL) {
            throw new com.slicko.common.error.ConflictException(
                    "SELLER_NOT_ACTIVE: profile changes are not allowed in status " + seller.getStatus());
        }

        String gstin = ApplicationService.normalizeUpper(request.gstin());
        String pan = ApplicationService.normalizeUpper(request.pan());
        ApplicationService.requireValidTaxIds(gstin, pan);

        boolean identityChanged = !Objects.equals(gstin, seller.getGstin())
                || !Objects.equals(pan, seller.getPan());

        seller.setBusinessName(request.businessName().trim());
        seller.setLegalName(ApplicationService.trimToNull(request.legalName()));
        seller.setContactEmail(request.contactEmail().trim().toLowerCase());
        seller.setContactPhone(request.contactPhone().trim());
        seller.setSupportEmail(ApplicationService.trimToNull(request.supportEmail()));
        seller.setGstin(gstin);
        seller.setPan(pan);
        AddressRequest address = request.address();
        if (address != null) {
            seller.setAddressLine1(ApplicationService.trimToNull(address.line1()));
            seller.setAddressLine2(ApplicationService.trimToNull(address.line2()));
            seller.setCity(ApplicationService.trimToNull(address.city()));
            seller.setState(ApplicationService.trimToNull(address.state()));
            seller.setPostalCode(ApplicationService.trimToNull(address.postalCode()));
            seller.setCountryCode(address.countryCode() == null ? "IN" : address.countryCode());
        }
        if (request.fulfilmentType() != null) {
            seller.setFulfilmentType(request.fulfilmentType());
        }
        sellerRepository.save(seller);

        if (identityChanged && seller.getStatus() == SellerStatus.APPROVED) {
            // Tax identity changed after approval: re-review (F-SELLER-04, PD-21).
            SellerApplication application = new SellerApplication();
            application.setSeller(seller);
            application.setApplicantAuthUserId(authUserId);
            application.setBusinessName(seller.getBusinessName());
            application.setBusinessType(seller.getBusinessType());
            application.setGstin(seller.getGstin());
            application.setPan(seller.getPan());
            application.setStatus(ApplicationStatus.PENDING_APPROVAL);
            applicationRepository.save(application);

            SellerStatus previous = seller.getStatus();
            seller.setStatus(SellerStatus.PENDING_APPROVAL);
            sellerRepository.save(seller);
            historyRecorder.record(seller, previous, SellerStatus.PENDING_APPROVAL, "IDENTITY_CHANGED",
                    "Tax identity changed; approval required again", new Actors(authUserId, "SELLER"));
            eventPublisher.applicationSubmitted(seller, application);
        }

        return toDetail(seller);
    }

    @Transactional(readOnly = true)
    public SellerResponse adminDetail(UUID sellerPublicId) {
        return toDetail(sellerLookup.requireByPublicId(sellerPublicId));
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryResponse> history(UUID sellerPublicId) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        return historyRepository.findBySellerIdOrderByOccurredAtDesc(seller.getId()).stream()
                .map(row -> new StatusHistoryResponse(row.getFromStatus(), row.getToStatus(),
                        row.getReasonCode(), row.getReason(), row.getActorAuthUserId(),
                        row.getActorRole(), row.getCorrelationId(), row.getOccurredAt()))
                .toList();
    }

    /** Paginated admin listing with full seller responses. */
    @Transactional(readOnly = true)
    public Page<SellerResponse> searchResponses(SellerStatus status, String query, int page, int size, String sort) {
        return search(status, query, page, size, sort).map(this::toDetail);
    }

    /** Paginated admin listing. Unknown sort field or size above 100 is rejected. */
    @Transactional(readOnly = true)
    public Page<Seller> search(SellerStatus status, String query, int page, int size, String sort) {
        if (size < 1 || size > 100) {
            throw new com.slicko.common.error.BusinessRuleException(
                    "VALIDATION_ERROR: size must be between 1 and 100");
        }
        Specification<Seller> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("businessName")),
                        "%" + query.trim().toLowerCase() + "%"));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return sellerRepository.findAll(spec, PageRequest.of(page, size, parseSort(sort)));
    }

    private static Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        if (!SORT_FIELDS.contains(field)) {
            throw new com.slicko.common.error.BusinessRuleException(
                    "INVALID_SORT_FIELD: allowed fields are createdAt, businessName, status, approvedAt");
        }
        Sort.Direction direction = parts.length > 1 && parts[1].trim().equalsIgnoreCase("asc")
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(direction, field);
    }

    private SellerResponse toDetail(Seller seller) {
        SellerApplication latest = applicationRepository
                .findFirstBySellerIdOrderBySubmittedAtDesc(seller.getId()).orElse(null);
        ApplicationResponse applicationResponse = ApplicationMapper.toResponse(latest);
        List<DocumentResponse> documents = documentRepository.findBySellerIdOrderByUploadedAtDesc(seller.getId())
                .stream().map(DocumentMapper::toResponse).toList();
        return SellerMapper.toResponse(seller, applicationResponse, documents);
    }
}
