-- With calculation_base = ITEM_SUBTOTAL (before discount) the base can exceed what the customer paid.
-- The V2 constraint made such seller orders impossible to post.
ALTER TABLE seller_commissions DROP CONSTRAINT chk_commission_order_total;
ALTER TABLE seller_commissions ADD CONSTRAINT chk_commission_order_total CHECK (seller_order_total_paise > 0);
