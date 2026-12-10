package com.slicko.commission.repository.spec;

import com.slicko.commission.domain.Settlement;
import com.slicko.commission.domain.enums.SettlementStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Admin settlement list filters (endpoint 11): seller, status, created-at range. Null means no filter. */
public final class SettlementSpecs {

    private SettlementSpecs() { }

    /** @param from inclusive, @param to exclusive */
    public static Specification<Settlement> filter(UUID sellerId, SettlementStatus status, Instant from, Instant to) {
        return Specification.allOf(
            sellerId == null ? Specification.<Settlement>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("sellerId"), sellerId),
            status == null ? Specification.<Settlement>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("status"), status),
            from == null ? Specification.<Settlement>unrestricted()
                : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from),
            to == null ? Specification.<Settlement>unrestricted()
                : (root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), to));
    }
}
