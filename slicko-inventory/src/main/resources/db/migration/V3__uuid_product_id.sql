-- Align inventory stock with the catalog product UUID:
--   * catalog products are addressed by their UUID public id (public_id),
--     not by the internal BIGINT id
--   * the old BIGINT product_id values cannot be converted to a catalog UUID,
--     so the local inventory rows are reset here (same approach as V2)
--   * stock_movements has no product_id column; it reaches the product through
--     inventory_id, so it needs no change. The index on product_id is kept and
--     now covers the UUID column.
-- This is a development-stage corrective migration; applied migrations are not edited.

DELETE FROM stock_movements;
DELETE FROM inventory_reservations;
DELETE FROM inventory;

DROP INDEX IF EXISTS idx_inventory_product_id;
DROP INDEX IF EXISTS idx_inventory_seller_id;

ALTER TABLE inventory DROP COLUMN IF EXISTS product_id;
ALTER TABLE inventory ADD COLUMN product_id UUID NOT NULL;

CREATE INDEX idx_inventory_product_id ON inventory (product_id);
CREATE INDEX idx_inventory_seller_id ON inventory (seller_id);
