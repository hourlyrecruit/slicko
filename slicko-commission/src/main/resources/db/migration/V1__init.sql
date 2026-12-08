-- commission_db - baseline schema for slicko-commission.
-- Source: docs/slicko/02-SERVICE-DOCUMENTATION/commission-service.md section 4.
-- Expand/contract migrations only; never edit an applied file.

CREATE TABLE commission_rules (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  scope VARCHAR(12) NOT NULL,
  category_id UUID,                                  -- external ref to catalog_db, no FK
  seller_id UUID,                                    -- external ref to seller_db, no FK
  rate_bps INT NOT NULL,
  calculation_base VARCHAR(32) NOT NULL DEFAULT 'ITEM_SUBTOTAL_AFTER_DISCOUNT',
  min_fee_paise BIGINT,
  max_fee_paise BIGINT,
  effective_from TIMESTAMPTZ NOT NULL DEFAULT now(),
  effective_to TIMESTAMPTZ,
  status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
  created_by UUID,
  notes VARCHAR(500),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_rules_scope CHECK (scope IN ('GLOBAL','CATEGORY','SELLER')),
  CONSTRAINT chk_rules_rate CHECK (rate_bps BETWEEN 0 AND 5000),
  CONSTRAINT chk_rules_base CHECK (calculation_base IN
    ('ITEM_SUBTOTAL','ITEM_SUBTOTAL_AFTER_DISCOUNT','ITEM_TOTAL_WITH_TAX')),
  CONSTRAINT chk_rules_min CHECK (min_fee_paise IS NULL OR min_fee_paise >= 0),
  CONSTRAINT chk_rules_max CHECK (max_fee_paise IS NULL OR max_fee_paise >= COALESCE(min_fee_paise, 0)),
  CONSTRAINT chk_rules_window CHECK (effective_to IS NULL OR effective_to > effective_from),
  CONSTRAINT chk_rules_status CHECK (status IN ('ACTIVE','INACTIVE')),
  CONSTRAINT chk_rules_target CHECK (
    (scope = 'GLOBAL'   AND category_id IS NULL     AND seller_id IS NULL) OR
    (scope = 'CATEGORY' AND category_id IS NOT NULL AND seller_id IS NULL) OR
    (scope = 'SELLER'   AND seller_id IS NOT NULL   AND category_id IS NULL)
  )
);
CREATE INDEX ix_commission_rules_scope ON commission_rules (scope, status, effective_from DESC);
-- Two open rules for the same target are not allowed.
CREATE UNIQUE INDEX uq_commission_rules_open_target
  ON commission_rules (scope,
                       COALESCE(category_id, '00000000-0000-0000-0000-000000000000'::uuid),
                       COALESCE(seller_id,   '00000000-0000-0000-0000-000000000000'::uuid))
  WHERE status = 'ACTIVE' AND effective_to IS NULL;

CREATE TABLE seller_commissions (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  seller_order_id UUID NOT NULL UNIQUE,              -- idempotency anchor
  order_id UUID NOT NULL,
  seller_id UUID NOT NULL,
  rule_id BIGINT REFERENCES commission_rules(id) ON DELETE SET NULL,
  rule_snapshot JSONB NOT NULL,
  gross_amount_paise BIGINT NOT NULL,
  commission_rate_bps INT NOT NULL,
  commission_amount_paise BIGINT NOT NULL,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  status VARCHAR(12) NOT NULL DEFAULT 'CALCULATED',
  calculated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  reversed_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_commission_gross CHECK (gross_amount_paise > 0),
  CONSTRAINT chk_commission_rate CHECK (commission_rate_bps BETWEEN 0 AND 5000),
  CONSTRAINT chk_commission_amount CHECK (commission_amount_paise >= 0
    AND commission_amount_paise <= gross_amount_paise),
  CONSTRAINT chk_commission_status CHECK (status IN ('CALCULATED','ADJUSTED','REVERSED'))
);
CREATE INDEX ix_commissions_order ON seller_commissions (order_id);
CREATE INDEX ix_commissions_seller ON seller_commissions (seller_id, calculated_at DESC);

CREATE TABLE seller_earnings (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  seller_id UUID NOT NULL,
  seller_order_id UUID NOT NULL,
  order_id UUID NOT NULL,
  entry_type VARCHAR(24) NOT NULL,
  gross_amount_paise BIGINT NOT NULL DEFAULT 0,
  commission_amount_paise BIGINT NOT NULL DEFAULT 0,
  adjustment_amount_paise BIGINT NOT NULL DEFAULT 0,
  net_amount_paise BIGINT NOT NULL,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
  eligible_at TIMESTAMPTZ,
  settled_at TIMESTAMPTZ,
  settlement_id UUID,
  reference_type VARCHAR(24),
  reference_id UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_earnings_entry_type CHECK (entry_type IN
    ('SALE','COMMISSION','REFUND_REVERSAL','CANCELLATION_REVERSAL','ADJUSTMENT','SETTLEMENT')),
  CONSTRAINT chk_earnings_gross CHECK (gross_amount_paise >= 0),
  CONSTRAINT chk_earnings_status CHECK (status IN ('PENDING','ELIGIBLE','SETTLED','REVERSED'))
);
CREATE UNIQUE INDEX uq_seller_earnings_entry
  ON seller_earnings (seller_order_id, entry_type,
                      COALESCE(reference_id, '00000000-0000-0000-0000-000000000000'::uuid));
CREATE INDEX ix_seller_earnings_seller_status ON seller_earnings (seller_id, status, created_at DESC);
CREATE INDEX ix_seller_earnings_settlement ON seller_earnings (settlement_id);

CREATE TABLE settlements (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  settlement_number VARCHAR(24) NOT NULL UNIQUE,
  seller_id UUID NOT NULL,
  period_start DATE NOT NULL,
  period_end DATE NOT NULL,
  gross_amount_paise BIGINT NOT NULL,
  commission_amount_paise BIGINT NOT NULL,
  adjustment_amount_paise BIGINT NOT NULL DEFAULT 0,
  net_payable_paise BIGINT NOT NULL,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  created_by UUID,
  reviewed_by UUID,
  approved_by UUID,
  paid_at TIMESTAMPTZ,
  payment_reference VARCHAR(64),
  failure_reason VARCHAR(255),
  notes VARCHAR(500),
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_settlement_period CHECK (period_end >= period_start),
  CONSTRAINT chk_settlement_gross CHECK (gross_amount_paise >= 0),
  CONSTRAINT chk_settlement_commission CHECK (commission_amount_paise >= 0),
  CONSTRAINT chk_settlement_identity CHECK (net_payable_paise =
    gross_amount_paise - commission_amount_paise + adjustment_amount_paise),
  CONSTRAINT chk_settlement_status CHECK (status IN
    ('DRAFT','PENDING_REVIEW','APPROVED','PAID','FAILED','CANCELLED')),
  -- A settlement is PAID only with a timestamp and a bank reference.
  CONSTRAINT chk_settlement_paid CHECK (status <> 'PAID'
    OR (paid_at IS NOT NULL AND payment_reference IS NOT NULL))
);
CREATE INDEX ix_settlements_seller ON settlements (seller_id, created_at DESC);
CREATE INDEX ix_settlements_status ON settlements (status, created_at DESC);

CREATE TABLE settlement_items (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  settlement_id BIGINT NOT NULL REFERENCES settlements(id) ON DELETE CASCADE,
  seller_earning_id BIGINT NOT NULL REFERENCES seller_earnings(id) ON DELETE RESTRICT,
  amount_paise BIGINT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_settlement_items_pair UNIQUE (settlement_id, seller_earning_id),
  -- A ledger entry is settled at most once.
  CONSTRAINT uq_settlement_items_earning UNIQUE (seller_earning_id)
);

CREATE TABLE commission_adjustments (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  seller_id UUID NOT NULL,
  seller_order_id UUID NOT NULL,
  refund_id UUID,
  adjustment_type VARCHAR(24) NOT NULL,
  amount_paise BIGINT NOT NULL,
  currency CHAR(3) NOT NULL DEFAULT 'INR',
  reason VARCHAR(255) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'APPLIED',
  created_by UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  applied_at TIMESTAMPTZ,
  CONSTRAINT chk_adjustment_type CHECK (adjustment_type IN
    ('REFUND','CANCELLATION','GOODWILL','MANUAL')),
  CONSTRAINT chk_adjustment_amount CHECK (amount_paise <> 0),
  CONSTRAINT chk_adjustment_status CHECK (status IN ('PENDING','APPLIED','REVERSED'))
);
CREATE INDEX ix_adjustments_seller ON commission_adjustments (seller_id, created_at DESC);
CREATE INDEX ix_adjustments_seller_order ON commission_adjustments (seller_order_id);

-- Transactional outbox: business change + event row in ONE transaction; a relay publishes.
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

-- Idempotent consumers: handler + this insert in ONE DB transaction.
CREATE TABLE processed_events (
  event_id UUID PRIMARY KEY,
  consumer VARCHAR(100) NOT NULL,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
