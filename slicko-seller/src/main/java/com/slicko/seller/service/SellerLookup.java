package com.slicko.seller.service;

import com.slicko.common.error.NotFoundException;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.repository.SellerRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Resolves the caller's own seller row from the token subject, or a seller by public id. */
@Component
public class SellerLookup {

    private final SellerRepository sellerRepository;

    public SellerLookup(SellerRepository sellerRepository) {
        this.sellerRepository = sellerRepository;
    }

    public Seller requireByAuthUser(UUID authUserId) {
        return findOptionalByAuthUser(authUserId)
                .orElseThrow(() -> new NotFoundException("SELLER_NOT_FOUND: no seller account for this user"));
    }

    public Optional<Seller> findOptionalByAuthUser(UUID authUserId) {
        return sellerRepository.findByAuthUserId(authUserId);
    }

    public Optional<Seller> findOptionalByPublicId(UUID publicId) {
        return sellerRepository.findByPublicId(publicId);
    }

    public Seller requireByPublicId(UUID publicId) {
        return sellerRepository.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("SELLER_NOT_FOUND: no seller with id " + publicId));
    }
}
