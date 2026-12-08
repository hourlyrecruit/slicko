-- payment_db - baseline schema for slicko-payment (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE payments (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL,                        -- no FK
  attempt_no INT NOT NULL DEFAULT 1,             -- max 3 Proposed
  rzp_order_id VARCHAR(40) NOT NULL UNIQUE,
  rzp_payment_id VARCHAR(40) UNIQUE,
  amount BIGINT NOT NULL, currency CHAR(3) NOT NULL DEFAULT 'INR',
  status VARCHAR(15) NOT NULL,                   -- CREATED, AUTHORIZED, CAPTURED, FAILED, EXPIRED
  idempotency_key VARCHAR(64) NOT NULL UNIQUE,
  version BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_payment_attempt UNIQUE (order_id, attempt_no)
);
CREATE TABLE payment_transactions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  payment_id UUID NOT NULL REFERENCES payments(id),
  type VARCHAR(10) NOT NULL,                     -- CREATE, VERIFY, WEBHOOK, REFUND
  status VARCHAR(15), raw_response JSONB,        -- REDACTED, never card data
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE refunds (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  payment_id UUID NOT NULL REFERENCES payments(id),
  rzp_refund_id VARCHAR(40) UNIQUE,
  amount BIGINT NOT NULL CHECK (amount > 0),     -- sum(refunds) <= captured (enforce in service)
  status VARCHAR(12) NOT NULL,                   -- INITIATED, PROCESSED, FAILED
  reason VARCHAR(200),
  idempotency_key VARCHAR(64) NOT NULL UNIQUE, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE payment_webhook_events (
  event_id VARCHAR(64) PRIMARY KEY,              -- Razorpay event id
  event_type VARCHAR(60) NOT NULL,
  payload JSONB NOT NULL,
  signature_valid BOOLEAN NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  processed_at TIMESTAMPTZ,
  status VARCHAR(10) NOT NULL DEFAULT 'RECEIVED' -- RECEIVED, PROCESSED, IGNORED, FAILED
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
