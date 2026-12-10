package com.slicko.commission.repository.spec;

import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.domain.enums.EarningEntryType;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Seller ledger filters (endpoint 2). The seller id is mandatory and always applied first, so a seller
 * can only ever reach their own lines, whatever the other filters are.
 */
public final class SellerEarningSpecs {

    private SellerEarningSpecs() { }

    /** @param from inclusive, @param to exclusive (both on created_at). Other arguments may be null. */
    public static Specification<SellerEarning> forSeller(UUID sellerId, EarningEntryType type, UUID settlementId,
                                                         Instant from, Instant to) {
        if (sellerId == null) throw new IllegalArgumentException("sellerId is required");
        return Specification.allOf(
            (root, query, cb) -> cb.equal(root.get("sellerId"), sellerId),
            type == null ? Specification.<SellerEarning>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("entryType"), type),
            settlementId == null ? Specification.<SellerEarning>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("settlementId"), settlementId),
            from == null ? Specification.<SellerEarning>unrestricted()
                : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from),
            to == null ? Specification.<SellerEarning>unrestricted()
                : (root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), to));
    }
}
