package com.slicko.commission.repository.spec;

import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.enums.CommissionStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Admin commission list filters (F-COM-08): seller, status, calculated-at range. Null means no filter. */
public final class SellerCommissionSpecs {

    private SellerCommissionSpecs() { }

    /** @param from inclusive, @param to exclusive */
    public static Specification<SellerCommission> filter(UUID sellerId, CommissionStatus status,
                                                         Instant from, Instant to) {
        return Specification.allOf(
            sellerId == null ? Specification.<SellerCommission>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("sellerId"), sellerId),
            status == null ? Specification.<SellerCommission>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("status"), status),
            from == null ? Specification.<SellerCommission>unrestricted()
                : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("calculatedAt"), from),
            to == null ? Specification.<SellerCommission>unrestricted()
                : (root, query, cb) -> cb.lessThan(root.<Instant>get("calculatedAt"), to));
    }
}
