package com.slicko.commission.service;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.domain.enums.CalculationBase;
import com.slicko.commission.dto.event.SellerOrderConfirmedPayload;
import org.springframework.stereotype.Component;

/** Pure calculation: no database access. */
@Component
public class CommissionCalculator {

    public long baseAmount(CalculationBase base, SellerOrderConfirmedPayload order) {
        return switch (base) {
            case ITEM_SUBTOTAL -> order.subtotalPaise();
            case ITEM_SUBTOTAL_AFTER_DISCOUNT -> order.subtotalPaise() - order.discountPaise();
            case ITEM_TOTAL_WITH_TAX -> order.subtotalPaise() - order.discountPaise() + order.taxPaise();
        };
    }

    /** Rate, then floor and cap, and never more than the base itself. */
    public long commission(CommissionRule rule, long basePaise) {
        long fee = MoneyMath.basisPoints(basePaise, rule.getRateBps());
        if (rule.getMinFeePaise() != null) fee = Math.max(fee, rule.getMinFeePaise());
        if (rule.getMaxFeePaise() != null) fee = Math.min(fee, rule.getMaxFeePaise());
        return Math.min(fee, basePaise);
    }
}
