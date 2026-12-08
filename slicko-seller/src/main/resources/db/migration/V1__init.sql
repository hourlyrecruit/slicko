-- seller_db - baseline schema for slicko-seller.
-- Source: docs/slicko/02-SERVICE-DOCUMENTATION/seller-service.md section 4.
-- Expand/contract migrations only; never edit an applied file.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE sellers (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  auth_user_id UUID NOT NULL,                       -- external ref to auth_db.users.public_id, no FK
  business_name VARCHAR(120) NOT NULL,
  legal_name VARCHAR(160),
  business_type VARCHAR(30) NOT NULL,
  contact_email VARCHAR(320) NOT NULL,
  contact_phone VARCHAR(20) NOT NULL,
  support_email VARCHAR(320),
  gstin VARCHAR(15),
  pan VARCHAR(10),
  address_line1 VARCHAR(200),
  address_line2 VARCHAR(200),
  city VARCHAR(80),
  state VARCHAR(80),
  postal_code VARCHAR(10),
  country_code CHAR(2) NOT NULL DEFAULT 'IN',
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL',
  fulfilment_type VARCHAR(20) NOT NULL DEFAULT 'SELLER_FULFILLED',
  approved_at TIMESTAMPTZ,
  approved_by UUID,
  suspended_at TIMESTAMPTZ,
  suspension_reason_code VARCHAR(40),
  deactivated_at TIMESTAMPTZ,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_sellers_auth_user UNIQUE (auth_user_id),
  CONSTRAINT chk_sellers_business_type CHECK (business_type IN
    ('INDIVIDUAL','PROPRIETORSHIP','PARTNERSHIP','PRIVATE_LIMITED','LLP','OTHER')),
  CONSTRAINT chk_sellers_status CHECK (status IN
    ('PENDING_APPROVAL','APPROVED','SUSPENDED','REJECTED','DEACTIVATED')),
  CONSTRAINT chk_sellers_fulfilment CHECK (fulfilment_type IN
    ('SELLER_FULFILLED','PLATFORM_ARRANGED')),
  CONSTRAINT chk_sellers_gstin CHECK (gstin IS NULL OR char_length(gstin) = 15),
  CONSTRAINT chk_sellers_pan CHECK (pan IS NULL OR char_length(pan) = 10)
);
CREATE INDEX ix_sellers_status ON sellers (status, created_at DESC);
CREATE INDEX ix_sellers_business_name_trgm ON sellers USING GIN (business_name gin_trgm_ops);

CREATE TABLE seller_applications (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  seller_id BIGINT NOT NULL REFERENCES sellers(id) ON DELETE CASCADE,
  applicant_auth_user_id UUID NOT NULL,
  business_name VARCHAR(120) NOT NULL,
  business_type VARCHAR(30) NOT NULL,
  gstin VARCHAR(15),
  pan VARCHAR(10),
  annual_turnover_paise BIGINT,
  category_focus VARCHAR(200),
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL',
  submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  reviewed_at TIMESTAMPTZ,
  reviewed_by UUID,
  rejection_reason_code VARCHAR(40),
  rejection_reason VARCHAR(500),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_applications_business_type CHECK (business_type IN
    ('INDIVIDUAL','PROPRIETORSHIP','PARTNERSHIP','PRIVATE_LIMITED','LLP','OTHER')),
  CONSTRAINT chk_applications_status CHECK (status IN
    ('PENDING_APPROVAL','APPROVED','REJECTED','WITHDRAWN')),
  CONSTRAINT chk_applications_turnover CHECK (annual_turnover_paise IS NULL OR annual_turnover_paise >= 0),
  CONSTRAINT chk_applications_rejection_code CHECK (rejection_reason_code IS NULL OR rejection_reason_code IN
    ('DOCUMENTS_INVALID','BUSINESS_NOT_ELIGIBLE','DUPLICATE_ACCOUNT','POLICY_VIOLATION','OTHER'))
);
CREATE INDEX ix_seller_applications_seller ON seller_applications (seller_id, submitted_at DESC);
-- At most one application awaiting a decision per seller.
CREATE UNIQUE INDEX uq_seller_applications_one_pending
  ON seller_applications (seller_id) WHERE status = 'PENDING_APPROVAL';

CREATE TABLE seller_documents (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  seller_id BIGINT NOT NULL REFERENCES sellers(id) ON DELETE CASCADE,
  application_id BIGINT REFERENCES seller_applications(id) ON DELETE SET NULL,
  document_type VARCHAR(30) NOT NULL,
  storage_key VARCHAR(512) NOT NULL,
  file_name VARCHAR(200) NOT NULL,
  content_type VARCHAR(100) NOT NULL,
  size_bytes BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  reviewed_by UUID,
  reviewed_at TIMESTAMPTZ,
  rejection_reason VARCHAR(300),
  uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_documents_type CHECK (document_type IN
    ('GST_CERTIFICATE','PAN_CARD','BANK_PROOF','ADDRESS_PROOF','OTHER')),
  CONSTRAINT chk_documents_content_type CHECK (content_type IN
    ('application/pdf','image/jpeg','image/png')),
  CONSTRAINT chk_documents_size CHECK (size_bytes > 0 AND size_bytes <= 10485760),
  CONSTRAINT chk_documents_status CHECK (status IN ('PENDING','VERIFIED','REJECTED'))
);
CREATE INDEX ix_seller_documents_seller ON seller_documents (seller_id, status);
CREATE INDEX ix_seller_documents_application ON seller_documents (application_id);

CREATE TABLE seller_status_history (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  seller_id BIGINT NOT NULL REFERENCES sellers(id) ON DELETE CASCADE,
  from_status VARCHAR(20),
  to_status VARCHAR(20) NOT NULL,
  reason_code VARCHAR(40),
  reason VARCHAR(500),
  actor_auth_user_id UUID,
  actor_role VARCHAR(20),
  correlation_id VARCHAR(64),
  occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_seller_status_history_seller ON seller_status_history (seller_id, occurred_at DESC);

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
