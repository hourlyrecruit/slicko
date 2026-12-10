package com.slicko.commission.service;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.repository.CommissionRuleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** SELLER beats CATEGORY beats GLOBAL, then the latest effectiveFrom wins. */
@Service
public class RuleResolutionService {

    private final CommissionRuleRepository rules;

    public RuleResolutionService(CommissionRuleRepository rules) {
        this.rules = rules;
    }

    public Optional<CommissionRule> resolve(UUID sellerId, Collection<UUID> categoryIds, Instant at) {
        List<CommissionRule> candidates = new ArrayList<>(rules.findEffectiveGlobalAndSeller(sellerId, at));
        if (!categoryIds.isEmpty()) candidates.addAll(rules.findEffectiveForCategories(categoryIds, at));

        Comparator<CommissionRule> byPrecedence = Comparator.comparingInt(r -> r.getScope().precedence());
        return candidates.stream().max(byPrecedence.thenComparing(CommissionRule::getEffectiveFrom));
    }
}
