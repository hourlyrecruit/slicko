-- user_db - baseline schema for slicko-user (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE customer_profiles (
  user_id UUID PRIMARY KEY,                    -- from Auth, no FK
  full_name VARCHAR(120),
  dob DATE, gender VARCHAR(10),
  avatar_s3_key VARCHAR(300),
  deleted_at TIMESTAMPTZ,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE customer_addresses (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL,
  label VARCHAR(30),
  recipient VARCHAR(120) NOT NULL, phone VARCHAR(20) NOT NULL,
  line1 VARCHAR(200) NOT NULL, line2 VARCHAR(200), landmark VARCHAR(120),
  city VARCHAR(80) NOT NULL, state VARCHAR(80) NOT NULL, pincode CHAR(6) NOT NULL,
  is_default BOOLEAN NOT NULL DEFAULT false,
  deleted_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_addr_user ON customer_addresses (user_id);
CREATE UNIQUE INDEX uq_addr_default ON customer_addresses (user_id) WHERE is_default AND deleted_at IS NULL;
-- Support module (Proposed, PDF s14.1)
CREATE TABLE support_tickets (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL, order_id UUID,
  subject VARCHAR(200) NOT NULL,
  status VARCHAR(15) NOT NULL DEFAULT 'OPEN',
  assigned_to UUID,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ticket_user ON support_tickets (user_id, created_at DESC);
CREATE TABLE support_messages (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  ticket_id UUID NOT NULL REFERENCES support_tickets(id),
  author_id UUID NOT NULL, author_type VARCHAR(10) NOT NULL,
  body TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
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
