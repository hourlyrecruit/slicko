package com.slicko.commission.service;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.domain.enums.CalculationBase;
import com.slicko.commission.domain.enums.RuleScope;
import com.slicko.commission.domain.enums.RuleStatus;
import com.slicko.commission.dto.request.RuleRequest;
import com.slicko.commission.dto.response.RuleResponse;
import com.slicko.commission.mapper.RuleMapper;
import com.slicko.commission.repository.CommissionRuleRepository;
import com.slicko.commission.repository.spec.CommissionRuleSpecs;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin rule management (F-COM-01, endpoints 4-7). */
@Service
@Transactional
public class CommissionRuleService {

    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final CommissionRuleRepository rules;
    private final RuleMapper mapper;

    public CommissionRuleService(CommissionRuleRepository rules, RuleMapper mapper) {
        this.rules = rules;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Page<RuleResponse> list(RuleScope scope, RuleStatus status, UUID sellerId, UUID categoryId,
                                   Pageable pageable) {
        return rules.findAll(CommissionRuleSpecs.filter(scope, status, sellerId, categoryId), pageable)
            .map(mapper::toResponse);
    }

    /**
     * An open-ended rule for the same target that started earlier is closed where the new one starts.
     * Any other overlap is rejected.
     */
    public RuleResponse create(RuleRequest req, UUID adminId) {
        Instant now = Instant.now();
        Instant from = req.effectiveFrom() == null ? now : req.effectiveFrom();
        if (from.isBefore(now.minus(CLOCK_SKEW))) {
            throw new BusinessRuleException("effectiveFrom must not be in the past");
        }
        CommissionRule rule = CommissionRule.create(req.scope(), req.categoryId(), req.sellerId(), req.rateBps(),
            baseOf(req), req.minFeePaise(), req.maxFeePaise(), from, req.effectiveTo(), adminId, req.notes());

        for (CommissionRule existing : overlapping(rule.getScope(), rule.getSellerId(), rule.getCategoryId(),
            from, req.effectiveTo())) {
            if (!existing.isOpenEnded() || !existing.getEffectiveFrom().isBefore(from)) {
                throw overlap();
            }
            existing.closeAt(from);
            // Flush now: the old row must stop being "open" before the new row is inserted.
            rules.saveAndFlush(existing);
        }
        return mapper.toResponse(rules.save(rule));
    }

    /** Only a rule that has not started yet can change. Its scope, target and start stay fixed. */
    public RuleResponse update(UUID ruleId, RuleRequest req) {
        CommissionRule rule = require(ruleId);
        if (rule.getStatus() != RuleStatus.ACTIVE || !rule.getEffectiveFrom().isAfter(Instant.now())) {
            throw new ConflictException("Only an active, future-dated rule can be updated");
        }
        if (req.scope() != rule.getScope()
            || !Objects.equals(req.sellerId(), rule.getSellerId())
            || !Objects.equals(req.categoryId(), rule.getCategoryId())
            || (req.effectiveFrom() != null && !req.effectiveFrom().equals(rule.getEffectiveFrom()))) {
            throw new BusinessRuleException("scope, target and effectiveFrom cannot be changed; create a new rule");
        }
        boolean clash = overlapping(rule.getScope(), rule.getSellerId(), rule.getCategoryId(),
            rule.getEffectiveFrom(), req.effectiveTo())
            .stream().anyMatch(other -> !other.getPublicId().equals(ruleId));
        if (clash) throw overlap();

        rule.revise(req.rateBps(), baseOf(req), req.minFeePaise(), req.maxFeePaise(),
            req.effectiveTo(), req.notes());
        return mapper.toResponse(rule);
    }

    /** Repeating the call is harmless. A predecessor already closed by this rule is not reopened. */
    public RuleResponse deactivate(UUID ruleId) {
        CommissionRule rule = require(ruleId);
        rule.deactivate();
        return mapper.toResponse(rule);
    }

    private static CalculationBase baseOf(RuleRequest req) {
        return req.calculationBase() == null
            ? CalculationBase.ITEM_SUBTOTAL_AFTER_DISCOUNT : req.calculationBase();
    }

    private List<CommissionRule> overlapping(RuleScope scope, UUID sellerId, UUID categoryId,
                                             Instant from, Instant to) {
        Instant end = to == null ? CommissionRuleRepository.FAR_FUTURE : to;
        return switch (scope) {
            case GLOBAL -> rules.findActiveOverlappingGlobal(from, end);
            case SELLER -> rules.findActiveOverlappingForSeller(sellerId, from, end);
            case CATEGORY -> rules.findActiveOverlappingForCategory(categoryId, from, end);
        };
    }

    private static ConflictException overlap() {
        return new ConflictException("RULE_OVERLAP: an active rule already covers this period");
    }

    private CommissionRule require(UUID ruleId) {
        return rules.findByPublicId(ruleId).orElseThrow(() -> new NotFoundException("Commission rule not found"));
    }
}
