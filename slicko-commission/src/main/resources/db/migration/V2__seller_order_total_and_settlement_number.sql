-- commission_db - V2: two additions the V1 baseline did not cover.
-- Forward-only; V1 is untouched.

-- 1. A refund reverses commission in proportion refund / seller-order total (commission-service.md 10.2).
--    The total (subtotal - discount + tax + shipping) is not recoverable from the commission base alone,
--    and money used in reconciliation belongs in a column, not in the rule_snapshot JSONB (database-overview.md 10).
ALTER TABLE seller_commissions ADD COLUMN seller_order_total_paise BIGINT;
UPDATE seller_commissions SET seller_order_total_paise = gross_amount_paise WHERE seller_order_total_paise IS NULL;
ALTER TABLE seller_commissions ALTER COLUMN seller_order_total_paise SET NOT NULL;
ALTER TABLE seller_commissions ADD CONSTRAINT chk_commission_order_total
    CHECK (seller_order_total_paise >= gross_amount_paise);

-- 2. Settlement numbers (STL-2026-000007) come from "a per-service sequence" (database-overview.md 4),
--    but V1 created none.
CREATE SEQUENCE settlement_number_seq START WITH 1 INCREMENT BY 1;
