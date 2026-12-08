-- order_db - baseline schema for slicko-order (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE orders (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_no VARCHAR(20) NOT NULL UNIQUE,
  user_id UUID NOT NULL,
  status VARCHAR(25) NOT NULL,                  -- see docs/06 state machine
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  subtotal BIGINT NOT NULL, discount BIGINT NOT NULL DEFAULT 0, tax BIGINT NOT NULL DEFAULT 0,
  shipping_fee BIGINT NOT NULL DEFAULT 0, total BIGINT NOT NULL,   -- paise
  coupon_code VARCHAR(30),
  shipping_address JSONB NOT NULL,              -- snapshot
  payment_status VARCHAR(15),                   -- mirror of Payment
  idempotency_key VARCHAR(64) NOT NULL,
  version BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_order_idem UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_orders_user ON orders (user_id, created_at DESC);
CREATE INDEX idx_orders_status ON orders (status, created_at);
CREATE TABLE order_items (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL REFERENCES orders(id),
  product_id UUID NOT NULL, sku VARCHAR(50) NOT NULL,
  name_snapshot VARCHAR(200) NOT NULL,
  unit_price BIGINT NOT NULL, discount BIGINT NOT NULL DEFAULT 0, tax BIGINT NOT NULL DEFAULT 0,
  line_total BIGINT NOT NULL, quantity INT NOT NULL CHECK (quantity > 0),
  attributes_snapshot JSONB
);
CREATE INDEX idx_order_items_order ON order_items (order_id);
CREATE TABLE order_status_history (
  id BIGSERIAL PRIMARY KEY,
  order_id UUID NOT NULL REFERENCES orders(id),
  from_status VARCHAR(25), to_status VARCHAR(25) NOT NULL,
  actor_type VARCHAR(10) NOT NULL, actor_id VARCHAR(64),   -- USER, ADMIN, SYSTEM
  reason VARCHAR(200),
  event_id UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_osh_order ON order_status_history (order_id, created_at);
CREATE TABLE cancellation_requests (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL REFERENCES orders(id),
  order_item_id UUID REFERENCES order_items(id),
  reason VARCHAR(60), comments VARCHAR(500),
  status VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',   -- REQUESTED, APPROVED, REJECTED, COMPLETED
  decided_by VARCHAR(64), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE return_requests (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL REFERENCES orders(id),
  order_item_id UUID REFERENCES order_items(id),
  reason VARCHAR(60), comments VARCHAR(500), quantity INT NOT NULL DEFAULT 1,
  status VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',
  decided_by VARCHAR(64), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE saga_state (
  order_id UUID PRIMARY KEY,
  step VARCHAR(40) NOT NULL, status VARCHAR(15) NOT NULL,
  deadline_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_saga_deadline ON saga_state (deadline_at) WHERE status = 'IN_PROGRESS';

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
