ALTER TABLE payments
  ADD COLUMN customer_auth_user_id UUID,
  ADD COLUMN request_hash CHAR(64),
  ADD COLUMN captured_at TIMESTAMPTZ,
  ADD COLUMN failed_at TIMESTAMPTZ,
  ADD COLUMN failure_code VARCHAR(64),
  ADD COLUMN failure_reason VARCHAR(255),
  ADD COLUMN method VARCHAR(32),
  ADD COLUMN expires_at TIMESTAMPTZ,
  ADD COLUMN order_confirmed_at TIMESTAMPTZ;

ALTER TABLE payments
  ADD CONSTRAINT ck_payments_positive_amount CHECK (amount > 0),
  ADD CONSTRAINT ck_payments_inr_currency CHECK (currency = 'INR'),
  ADD CONSTRAINT ck_payments_status CHECK (status IN ('CREATED', 'AUTHORIZED', 'CAPTURED', 'FAILED', 'EXPIRED')),
  ADD CONSTRAINT ck_payments_attempt_no CHECK (attempt_no BETWEEN 1 AND 3);

CREATE INDEX idx_payments_order_id ON payments (order_id);
CREATE INDEX idx_payments_status_created ON payments (status, created_at DESC);
CREATE UNIQUE INDEX uq_payments_one_active_per_order
  ON payments (order_id) WHERE status IN ('CREATED', 'AUTHORIZED', 'CAPTURED');

ALTER TABLE refunds
  ADD COLUMN order_id UUID,
  ADD COLUMN seller_order_id UUID,
  ADD COLUMN reason_code VARCHAR(40),
  ADD COLUMN processed_at TIMESTAMPTZ,
  ADD COLUMN failed_at TIMESTAMPTZ,
  ADD COLUMN failure_reason VARCHAR(255),
  ADD COLUMN attempt_count INT NOT NULL DEFAULT 0;
ALTER TABLE refunds
  ADD COLUMN request_hash CHAR(64),
  ADD COLUMN initiated_by UUID,
  ADD COLUMN retry_after TIMESTAMPTZ;

ALTER TABLE refunds
  ADD CONSTRAINT ck_refunds_status CHECK (status IN ('INITIATED', 'PROCESSED', 'FAILED'));

CREATE INDEX idx_refunds_status_created ON refunds (status, created_at);
CREATE INDEX idx_webhook_events_status_received ON payment_webhook_events (status, received_at);

CREATE TABLE payment_reconciliation_cases (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  payment_id UUID NOT NULL REFERENCES payments(id),
  reason VARCHAR(60) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED')),
  first_detected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  last_detected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  resolved_at TIMESTAMPTZ,
  CONSTRAINT uq_payment_reconciliation_case UNIQUE (payment_id, reason)
);

CREATE INDEX idx_payment_reconciliation_open
  ON payment_reconciliation_cases (last_detected_at) WHERE status = 'OPEN';
