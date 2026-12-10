package com.slicko.seller.service;

import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.InvalidStateTransitionException;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import com.slicko.seller.client.AuthRoleClient;
import com.slicko.seller.dto.request.DecisionRequest;
import com.slicko.seller.dto.request.DeactivateRequest;
import com.slicko.seller.dto.request.RejectRequest;
import com.slicko.seller.dto.request.SuspendRequest;
import com.slicko.seller.dto.response.SellerStatusChangeResponse;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.enums.ApplicationStatus;
import com.slicko.seller.enums.RejectionReasonCode;
import com.slicko.seller.enums.SellerStatus;
import com.slicko.seller.messaging.producer.SellerEventPublisher;
import com.slicko.seller.repository.SellerApplicationRepository;
import com.slicko.seller.repository.SellerRepository;
import com.slicko.seller.util.Actors;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin review decisions (F-SELLER-06 to F-SELLER-10). */
@Service
public class SellerDecisionService {

    private final SellerRepository sellerRepository;
    private final SellerApplicationRepository applicationRepository;
    private final SellerLookup sellerLookup;
    private final DocumentService documentService;
    private final StatusHistoryRecorder historyRecorder;
    private final SellerEventPublisher eventPublisher;
    private final AuthRoleClient authRoleClient;

    public SellerDecisionService(SellerRepository sellerRepository,
                                 SellerApplicationRepository applicationRepository,
                                 SellerLookup sellerLookup,
                                 DocumentService documentService,
                                 StatusHistoryRecorder historyRecorder,
                                 SellerEventPublisher eventPublisher,
                                 AuthRoleClient authRoleClient) {
        this.sellerRepository = sellerRepository;
        this.applicationRepository = applicationRepository;
        this.sellerLookup = sellerLookup;
        this.documentService = documentService;
        this.historyRecorder = historyRecorder;
        this.eventPublisher = eventPublisher;
        this.authRoleClient = authRoleClient;
    }

    @Transactional
    public SellerStatusChangeResponse approve(UUID sellerPublicId, Actors actor, DecisionRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        if (seller.getAuthUserId().equals(actor.authUserId())) {
            throw new SlickoException(ErrorCode.FORBIDDEN,
                    "SELF_APPROVAL_FORBIDDEN: a reviewer cannot approve their own application");
        }

        SellerApplication pending = applicationRepository
                .findFirstBySellerIdAndStatusOrderBySubmittedAtDesc(seller.getId(), ApplicationStatus.PENDING_APPROVAL)
                .orElse(null);
        if (pending == null) {
            if (seller.getStatus() == SellerStatus.APPROVED) {
                return changeResponse(seller);                       // idempotent repeat: no new event
            }
            throw new ConflictException("APPLICATION_ALREADY_DECIDED: there is no application awaiting a decision");
        }
        if (!SellerStatusPolicy.canTransition(seller.getStatus(), SellerStatus.APPROVED)) {
            throw new InvalidStateTransitionException(
                    "INVALID_STATE_TRANSITION: cannot approve a seller in status " + seller.getStatus());
        }
        if (!documentService.hasRequiredDocument(seller.getId())) {
            throw new BusinessRuleException(
                    "PREREQUISITES_NOT_MET: a GST_CERTIFICATE or PAN_CARD is required before approval");
        }

        SellerStatus previous = seller.getStatus();
        Instant now = Instant.now();
        pending.setStatus(ApplicationStatus.APPROVED);
        pending.setReviewedAt(now);
        pending.setReviewedBy(actor.authUserId());
        applicationRepository.save(pending);

        seller.setStatus(SellerStatus.APPROVED);
        if (seller.getApprovedAt() == null) seller.setApprovedAt(now);
        seller.setApprovedBy(actor.authUserId());
        sellerRepository.save(seller);

        historyRecorder.record(seller, previous, SellerStatus.APPROVED, null, note(request), actor);
        eventPublisher.approved(seller);
        return changeResponse(seller);
    }

    @Transactional
    public SellerStatusChangeResponse reject(UUID sellerPublicId, Actors actor, RejectRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        SellerApplication pending = applicationRepository
                .findFirstBySellerIdAndStatusOrderBySubmittedAtDesc(seller.getId(), ApplicationStatus.PENDING_APPROVAL)
                .orElseThrow(() -> new ConflictException(
                        "APPLICATION_ALREADY_DECIDED: there is no application awaiting a decision"));
        if (request.reasonCode() == RejectionReasonCode.OTHER
                && (request.reason() == null || request.reason().trim().length() < 5)) {
            throw new BusinessRuleException(
                    "VALIDATION_ERROR: a reason of at least 5 characters is required when the code is OTHER");
        }

        SellerStatus previous = seller.getStatus();
        Instant now = Instant.now();
        String reason = trimToNull(request.reason());
        pending.setStatus(ApplicationStatus.REJECTED);
        pending.setReviewedAt(now);
        pending.setReviewedBy(actor.authUserId());
        pending.setRejectionReasonCode(request.reasonCode());
        pending.setRejectionReason(reason);
        applicationRepository.save(pending);

        seller.setStatus(SellerStatus.REJECTED);
        sellerRepository.save(seller);

        historyRecorder.record(seller, previous, SellerStatus.REJECTED, request.reasonCode().name(), reason, actor);
        eventPublisher.rejected(seller, request.reasonCode().name(), reason);
        return changeResponse(seller);
    }

    @Transactional
    public SellerStatusChangeResponse suspend(UUID sellerPublicId, Actors actor, SuspendRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        if (seller.getStatus() == SellerStatus.SUSPENDED) {
            return changeResponse(seller);                            // idempotent repeat: no new event
        }
        if (!SellerStatusPolicy.canTransition(seller.getStatus(), SellerStatus.SUSPENDED)) {
            throw new InvalidStateTransitionException(
                    "INVALID_STATE_TRANSITION: cannot suspend a seller in status " + seller.getStatus());
        }

        SellerStatus previous = seller.getStatus();
        seller.setStatus(SellerStatus.SUSPENDED);
        seller.setSuspendedAt(Instant.now());
        seller.setSuspensionReasonCode(trimToNull(request.reasonCode()));
        sellerRepository.save(seller);

        historyRecorder.record(seller, previous, SellerStatus.SUSPENDED,
                trimToNull(request.reasonCode()), request.reason(), actor);
        eventPublisher.suspended(seller, trimToNull(request.reasonCode()), request.reason(),
                Boolean.TRUE.equals(request.blockFulfilment()));
        authRoleClient.revokeSellerRole(seller.getAuthUserId());
        return changeResponse(seller);
    }

    @Transactional
    public SellerStatusChangeResponse reinstate(UUID sellerPublicId, Actors actor, DecisionRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        if (!SellerStatusPolicy.canTransition(seller.getStatus(), SellerStatus.APPROVED)) {
            throw new InvalidStateTransitionException(
                    "INVALID_STATE_TRANSITION: only a suspended seller can be reinstated, found " + seller.getStatus());
        }

        SellerStatus previous = seller.getStatus();
        seller.setStatus(SellerStatus.APPROVED);
        seller.setSuspendedAt(null);
        seller.setSuspensionReasonCode(null);
        sellerRepository.save(seller);

        historyRecorder.record(seller, previous, SellerStatus.APPROVED, null, note(request), actor);
        eventPublisher.reinstated(seller);
        return changeResponse(seller);
    }

    @Transactional
    public SellerStatusChangeResponse deactivate(UUID sellerPublicId, Actors actor, DeactivateRequest request) {
        Seller seller = sellerLookup.requireByPublicId(sellerPublicId);
        if (!SellerStatusPolicy.canTransition(seller.getStatus(), SellerStatus.DEACTIVATED)) {
            throw new InvalidStateTransitionException(
                    "INVALID_STATE_TRANSITION: cannot deactivate a seller in status " + seller.getStatus());
        }

        SellerStatus previous = seller.getStatus();
        seller.setStatus(SellerStatus.DEACTIVATED);
        seller.setDeactivatedAt(Instant.now());
        sellerRepository.save(seller);

        historyRecorder.record(seller, previous, SellerStatus.DEACTIVATED, null, request.reason(), actor);
        eventPublisher.deactivated(seller, request.reason());
        authRoleClient.revokeSellerRole(seller.getAuthUserId());
        return changeResponse(seller);
    }

    private static SellerStatusChangeResponse changeResponse(Seller seller) {
        return new SellerStatusChangeResponse(seller.getPublicId(), seller.getStatus(), seller.getApprovedAt(),
                seller.getApprovedBy(), Instant.now());
    }

    private static String note(DecisionRequest request) {
        return request == null ? null : trimToNull(request.note());
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
