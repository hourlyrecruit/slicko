package com.slicko.user.service;

import com.slicko.common.error.NotFoundException;
import com.slicko.user.dto.request.UpdateProfileRequest;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.repository.CustomerProfileRepository;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {
    private final CustomerProfileRepository profileRepo;
    private final OutboxService outboxService;

    public ProfileService(CustomerProfileRepository profileRepo, OutboxService outboxService) {
        this.profileRepo = profileRepo;
        this.outboxService = outboxService;
    }

    @Transactional(readOnly = true)
    public CustomerProfile getOwn(UUID authUserId) {
        return profileRepo.findByAuthUserId(authUserId)
                .orElseThrow(() -> new NotFoundException("PROFILE_NOT_FOUND"));
    }

    @Transactional
    public CustomerProfile updateOwn(UUID authUserId, UpdateProfileRequest req, boolean patch) {
        CustomerProfile p = getOwn(authUserId);
        if (req.firstName() != null) p.setFirstName(req.firstName());
        if (req.lastName() != null) p.setLastName(req.lastName());
        if (req.displayName() != null) p.setDisplayName(req.displayName());
        if (req.phone() != null) p.setPhone(req.phone());
        if (req.avatarKey() != null) p.setAvatarKey(req.avatarKey());
        if (req.marketingOptIn() != null) p.setMarketingOptIn(req.marketingOptIn());
        p.setUpdatedAt(OffsetDateTime.now());
        try {
            return profileRepo.saveAndFlush(p);
        } catch (org.springframework.dao.OptimisticLockingFailureException e) {
            throw new com.slicko.common.error.ConflictException("CONCURRENT_MODIFICATION");
        }
    }

    @Transactional(readOnly = true)
    public CustomerProfile getByPublicId(UUID publicId) {
        return profileRepo.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("PROFILE_NOT_FOUND"));
    }

    @Transactional
    public CustomerProfile createFromRegistration(UUID authUserId, String email, String firstName, String lastName) {
        if (profileRepo.existsByAuthUserId(authUserId)) {
            return profileRepo.findByAuthUserId(authUserId).orElseThrow();
        }
        CustomerProfile p = new CustomerProfile();
        p.setAuthUserId(authUserId);
        p.setEmail(email == null ? "" : email.toLowerCase());
        p.setFirstName(blankToNull(firstName));
        p.setLastName(blankToNull(lastName));
        p.setStatus(com.slicko.user.enums.ProfileStatus.ACTIVE);
        p.setCreatedAt(OffsetDateTime.now());
        p.setUpdatedAt(OffsetDateTime.now());
        CustomerProfile saved = profileRepo.save(p);
        outboxService.publishCustomerProfileCreated(saved.getPublicId(), saved.getAuthUserId(), saved.getEmail(), saved.getFirstName(), saved.getLastName());
        return saved;
    }

    @Transactional
    public void markEmailVerified(UUID authUserId) {
        profileRepo.findByAuthUserId(authUserId).ifPresent(p -> {
            p.setEmailVerified(true);
            p.setUpdatedAt(OffsetDateTime.now());
            profileRepo.save(p);
        });
    }

    private String blankToNull(String s) {
        if (s == null || s.isBlank()) return null;
        return s;
    }
}