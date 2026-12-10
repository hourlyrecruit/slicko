package com.slicko.commission.exception;

import com.slicko.common.error.BusinessRuleException;
import java.util.UUID;

/** No active rule matched. Nothing is posted; the consumer should retry, then dead-letter and alert. */
public class NoApplicableRuleException extends BusinessRuleException {
    public NoApplicableRuleException(UUID sellerOrderId) {
        super("NO_APPLICABLE_RULE: no active commission rule for seller order " + sellerOrderId);
    }
}
