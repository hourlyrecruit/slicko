-- Align inventory with the documented reservation contract
-- (docs/slicko/02-SERVICE-DOCUMENTATION/inventory-service.md s6.4-6.5):
--   * seller is identified by the catalog UUID, not a BIGINT
--   * inventory is unique per (seller_id, sku)
--   * a reservation has a UUID public id, a reservation key and a UUID order id
--
-- The old schema cannot represent catalog UUIDs, so the local inventory rows are reset here.
-- This is a development-stage corrective migration; applied migrations are not edited.

DROP TABLE IF EXISTS inventory_reservations;

DELETE FROM stock_movements;
DELETE FROM inventory;

ALTER TABLE inventory DROP CONSTRAINT IF EXISTS uk_inventory_product_seller;
ALTER TABLE inventory DROP COLUMN IF EXISTS seller_id;
ALTER TABLE inventory ADD COLUMN seller_id UUID NOT NULL;

CREATE UNIQUE INDEX uk_inventory_seller_sku ON inventory (seller_id, sku);
CREATE INDEX idx_inventory_seller_id ON inventory (seller_id);

CREATE TABLE inventory_reservations (
  id BIGSERIAL PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  reservation_key VARCHAR(100) NOT NULL,
  inventory_id BIGINT NOT NULL REFERENCES inventory(id),
  order_id UUID NOT NULL,
  sku VARCHAR(100) NOT NULL,
  quantity INT NOT NULL CHECK (quantity > 0),
  status VARCHAR(30) NOT NULL,
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uk_reservation_key_sku ON inventory_reservations (reservation_key, sku);
CREATE INDEX idx_reservation_public_id ON inventory_reservations (public_id);
CREATE INDEX idx_reservation_order_id ON inventory_reservations (order_id);
CREATE INDEX idx_reservation_status ON inventory_reservations (status);
CREATE INDEX idx_reservation_expiry ON inventory_reservations (expires_at);
