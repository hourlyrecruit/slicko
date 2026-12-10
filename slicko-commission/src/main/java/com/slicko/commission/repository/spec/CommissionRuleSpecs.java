package com.slicko.commission.repository.spec;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.domain.enums.RuleScope;
import com.slicko.commission.domain.enums.RuleStatus;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Optional filters for the admin rule list. A null argument means "do not filter on this".
 * Specifications are used instead of "(:x is null or ...)" JPQL because null parameters of some types
 * (UUID, Instant) are unreliable on PostgreSQL.
 */
public final class CommissionRuleSpecs {

    private CommissionRuleSpecs() { }

    public static Specification<CommissionRule> filter(RuleScope scope, RuleStatus status,
                                                       UUID sellerId, UUID categoryId) {
        return Specification.allOf(
            scope == null ? Specification.<CommissionRule>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("scope"), scope),
            status == null ? Specification.<CommissionRule>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("status"), status),
            sellerId == null ? Specification.<CommissionRule>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("sellerId"), sellerId),
            categoryId == null ? Specification.<CommissionRule>unrestricted()
                : (root, query, cb) -> cb.equal(root.get("categoryId"), categoryId));
    }
}
