package com.slicko.commission.service;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.dto.event.SellerOrderConfirmedPayload;
import com.slicko.commission.exception.NoApplicableRuleException;
import com.slicko.commission.messaging.producer.CommissionEventPublisher;
import com.slicko.commission.repository.SellerCommissionRepository;
import com.slicko.commission.repository.SellerEarningRepository;
import com.slicko.common.error.BusinessRuleException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** F-COM-02: commission row, SALE and COMMISSION ledger lines and the event, in one transaction. */
@Service
public class CommissionPostingService {

    private final SellerCommissionRepository commissions;
    private final SellerEarningRepository earnings;
    private final RuleResolutionService ruleResolution;
    private final CommissionCalculator calculator;
    private final CommissionEventPublisher events;
    private final ObjectMapper objectMapper;

    public CommissionPostingService(SellerCommissionRepository commissions, SellerEarningRepository earnings,
                                    RuleResolutionService ruleResolution, CommissionCalculator calculator,
                                    CommissionEventPublisher events, ObjectMapper objectMapper) {
        this.commissions = commissions;
        this.earnings = earnings;
        this.ruleResolution = ruleResolution;
        this.calculator = calculator;
        this.events = events;
        this.objectMapper = objectMapper;
    }

    /**
     * @param confirmedAt the event's occurredAt: the rule in force at confirmation applies, even on a late retry
     */
    @Transactional
    public void post(SellerOrderConfirmedPayload order, Instant confirmedAt) {
        if (commissions.existsBySellerOrderId(order.sellerOrderId())) return;    // duplicate delivery
        if (!"INR".equals(order.currency())) {
            throw new BusinessRuleException("Unsupported currency: " + order.currency());
        }
        List<UUID> categoryIds = order.items() == null ? List.of() : order.items().stream()
            .map(SellerOrderConfirmedPayload.Item::categoryId)
            .filter(Objects::nonNull).distinct().toList();

        CommissionRule rule = ruleResolution.resolve(order.sellerId(), categoryIds, confirmedAt)
            .orElseThrow(() -> new NoApplicableRuleException(order.sellerOrderId()));

        long base = calculator.baseAmount(rule.getCalculationBase(), order);
        long fee = calculator.commission(rule, base);

        SellerCommission commission = commissions.save(SellerCommission.calculated(
            order.sellerOrderId(), order.orderId(), order.sellerId(), rule, snapshot(rule),
            base, order.totalPaise(), rule.getRateBps(), fee, order.currency(), Instant.now()));

        earnings.save(SellerEarning.sale(order.sellerId(), order.sellerOrderId(), order.orderId(),
            base, order.currency(), commission.getPublicId()));
        earnings.save(SellerEarning.commission(order.sellerId(), order.sellerOrderId(), order.orderId(),
            fee, order.currency(), commission.getPublicId()));

        events.commissionCalculated(commission);
    }

    private String snapshot(CommissionRule rule) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("ruleId", rule.getPublicId());
        s.put("scope", rule.getScope());
        s.put("rateBps", rule.getRateBps());
        s.put("calculationBase", rule.getCalculationBase());
        s.put("minFeePaise", rule.getMinFeePaise());
        s.put("maxFeePaise", rule.getMaxFeePaise());
        s.put("effectiveFrom", rule.getEffectiveFrom());
        return objectMapper.writeValueAsString(s);
    }
}
