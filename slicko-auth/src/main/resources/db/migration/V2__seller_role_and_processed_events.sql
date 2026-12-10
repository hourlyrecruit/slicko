-- SELLER role (id 5) was omitted from V1 baseline.
INSERT INTO roles(id,name) VALUES (5,'SELLER') ON CONFLICT (id) DO NOTHING;

-- Idempotency ledger for Kafka consumers (F-AUTH-09).
CREATE TABLE processed_events (
  id BIGSERIAL PRIMARY KEY,
  consumer_group VARCHAR(60) NOT NULL,
  event_id UUID NOT NULL,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (consumer_group, event_id)
);
CREATE INDEX idx_processed_events_group ON processed_events (consumer_group, processed_at DESC);