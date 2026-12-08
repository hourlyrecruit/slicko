-- shipping_db - baseline schema for slicko-shipping (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE shipments (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL UNIQUE,
  carrier VARCHAR(40), awb VARCHAR(60),
  status VARCHAR(25) NOT NULL,
  shipped_at TIMESTAMPTZ, delivered_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE shipment_tracking (
  id BIGSERIAL PRIMARY KEY,
  shipment_id UUID NOT NULL REFERENCES shipments(id),
  status VARCHAR(25) NOT NULL, location VARCHAR(120), note VARCHAR(300),
  carrier_event_id VARCHAR(64) UNIQUE,           -- dedupe
  occurred_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE delivery_status_history (
  id BIGSERIAL PRIMARY KEY,
  shipment_id UUID NOT NULL REFERENCES shipments(id),
  from_status VARCHAR(25), to_status VARCHAR(25) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE serviceable_pincodes (
  pincode CHAR(6) PRIMARY KEY,
  serviceable BOOLEAN NOT NULL DEFAULT true,
  eta_days INT, shipping_fee BIGINT,             -- Requires Business Confirmation
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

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
