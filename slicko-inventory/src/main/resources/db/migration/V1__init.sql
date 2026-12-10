-- inventory_db - baseline schema for slicko-inventory
CREATE TABLE inventory (
  id BIGSERIAL PRIMARY KEY,
  product_id BIGINT NOT NULL,
  seller_id BIGINT NOT NULL,
  sku VARCHAR(100) NOT NULL,
  total_quantity INT NOT NULL DEFAULT 0,
  reserved_quantity INT NOT NULL DEFAULT 0,
  available_quantity INT NOT NULL DEFAULT 0,
  low_stock_threshold INT NOT NULL DEFAULT 5,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  updated_at TIMESTAMP NOT NULL DEFAULT now(),
  CONSTRAINT uk_inventory_product_seller UNIQUE (product_id, seller_id)
);
CREATE INDEX idx_inventory_product_id ON inventory (product_id);
CREATE INDEX idx_inventory_seller_id ON inventory (seller_id);

CREATE TABLE inventory_reservations (
  id BIGSERIAL PRIMARY KEY,
  inventory_id BIGINT NOT NULL REFERENCES inventory(id),
  order_id BIGINT NOT NULL,
  quantity INT NOT NULL CHECK (quantity > 0),
  status VARCHAR(30) NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  updated_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_reservation_order_id ON inventory_reservations (order_id);
CREATE INDEX idx_reservation_status ON inventory_reservations (status);
CREATE INDEX idx_reservation_expiry ON inventory_reservations (expires_at);

CREATE TABLE stock_movements (
  id BIGSERIAL PRIMARY KEY,
  inventory_id BIGINT NOT NULL REFERENCES inventory(id),
  movement_type VARCHAR(30) NOT NULL,
  quantity INT NOT NULL,
  reference_id VARCHAR(255),
  reason_code VARCHAR(50),
  description VARCHAR(500),
  created_by BIGINT,
  created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_movement_inventory_id ON stock_movements (inventory_id);
CREATE INDEX idx_movement_reference_id ON stock_movements (reference_id);
CREATE INDEX idx_movement_created_at ON stock_movements (created_at);

CREATE TABLE inventory_outbox_events (
  id BIGSERIAL PRIMARY KEY,
  event_id VARCHAR(100) NOT NULL UNIQUE,
  topic VARCHAR(150) NOT NULL,
  event_key VARCHAR(200),
  event_type VARCHAR(100) NOT NULL,
  payload TEXT NOT NULL,
  status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
  attempts INT NOT NULL DEFAULT 0,
  next_attempt_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  published_at TIMESTAMP,
  last_error TEXT
);
CREATE INDEX idx_outbox_status_created ON inventory_outbox_events (status, created_at);
