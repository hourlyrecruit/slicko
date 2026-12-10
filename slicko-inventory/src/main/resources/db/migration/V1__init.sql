-- inventory_db - baseline schema for slicko-inventory (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE inventory (
  id BIGSERIAL PRIMARY KEY,
  sku VARCHAR(50) NOT NULL,                      -- no FK to catalog_db
  warehouse_id INT NOT NULL DEFAULT 1,           -- Future multi-warehouse
  on_hand INT NOT NULL DEFAULT 0,
  reserved INT NOT NULL DEFAULT 0,
  low_stock_threshold INT NOT NULL DEFAULT 5,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_inventory_sku_wh UNIQUE (sku, warehouse_id),
  CONSTRAINT chk_on_hand CHECK (on_hand >= 0),
  CONSTRAINT chk_reserved CHECK (reserved >= 0 AND reserved <= on_hand)
);
CREATE TABLE inventory_reservations (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  inventory_id BIGINT NOT NULL REFERENCES inventory(id),
  order_id UUID NOT NULL,
  sku VARCHAR(50) NOT NULL,
  quantity INT NOT NULL CHECK (quantity > 0),
  status VARCHAR(12) NOT NULL,                   -- RESERVED, COMMITTED, RELEASED, EXPIRED
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_reservation_order_sku UNIQUE (order_id, sku)
);
CREATE INDEX idx_reservation_order ON inventory_reservations (order_id);
CREATE INDEX idx_reservation_expiry ON inventory_reservations (expires_at) WHERE status = 'RESERVED';
CREATE TABLE stock_movements (
  id BIGSERIAL PRIMARY KEY,
  sku VARCHAR(50) NOT NULL,
  type VARCHAR(12) NOT NULL,                     -- RECEIVE, ADJUST, RESERVE, RELEASE, DEDUCT, RETURN
  quantity INT NOT NULL,                         -- signed
  reference_type VARCHAR(20), reference_id VARCHAR(64),
  reason VARCHAR(200), actor VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_movements_sku ON stock_movements (sku, created_at);
-- Atomic reserve (PDF s24) - the ONLY way to reserve:
--   UPDATE inventory SET reserved = reserved + :qty, version = version + 1
--   WHERE sku = :sku AND (on_hand - reserved) >= :qty;   -- rows=1 ok, rows=0 -> INVENTORY_REJECTED

-- Transactional outbox (PDF s28): business change + event row in ONE transaction; relay publishes.
CREATE TABLE outbox_events (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  aggregate_id VARCHAR(64) NOT NULL,
  topic VARCHAR(100) NOT NULL,
  event_key VARCHAR(100) NOT NULL,
  event_type VARCHAR(60) NOT NULL,
  payload JSONB NOT NULL,
  headers JSONB,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  published_at TIMESTAMPTZ
);
CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;

-- Idempotent consumers (PDF s28): handler + this insert in ONE DB transaction.
CREATE TABLE processed_events (
  event_id UUID PRIMARY KEY,
  consumer VARCHAR(100) NOT NULL,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
