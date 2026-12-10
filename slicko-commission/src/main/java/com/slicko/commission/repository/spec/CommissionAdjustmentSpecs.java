package com.slicko.commission.repository.spec;

import com.slicko.commission.domain.CommissionAdjustment;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Admin adjustment list filters (F-COM-08): seller and created-at range. Null means no filter. */
public final class CommissionAdjustmentSpecs {

    private CommissionAdjustmentSpecs() { }

    /** @param from inclusive, @param to exclusive */
    public static Specification<CommissionAdjustment> filter(UUID sellerId, Instant from, Instant to) {
        return Specification.allOf(
            sellerId == null ? Specification.<CommissionAdjustment>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("sellerId"), sellerId),
            from == null ? Specification.<CommissionAdjustment>unrestricted()
                : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from),
            to == null ? Specification.<CommissionAdjustment>unrestricted()
                : (root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), to));
    }
}
