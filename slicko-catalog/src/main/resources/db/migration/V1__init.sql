-- catalog_db - baseline schema for slicko-catalog (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE TABLE categories (
  id BIGSERIAL PRIMARY KEY,
  parent_id BIGINT REFERENCES categories(id),
  name VARCHAR(120) NOT NULL, slug VARCHAR(140) NOT NULL UNIQUE,
  position INT NOT NULL DEFAULT 0, active BOOLEAN NOT NULL DEFAULT true,
  deleted_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE brands (
  id BIGSERIAL PRIMARY KEY,
  name VARCHAR(120) NOT NULL, slug VARCHAR(140) NOT NULL UNIQUE,
  logo_s3_key VARCHAR(300), active BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE products (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  category_id BIGINT NOT NULL REFERENCES categories(id),
  brand_id BIGINT REFERENCES brands(id),
  seller_id UUID,                               -- nullable: Future multi-vendor
  name VARCHAR(200) NOT NULL, slug VARCHAR(220) NOT NULL UNIQUE,
  description TEXT,
  specifications JSONB NOT NULL DEFAULT '{}'::jsonb,
  status VARCHAR(15) NOT NULL DEFAULT 'DRAFT',  -- DRAFT, ACTIVE, INACTIVE
  hsn_code VARCHAR(10),                          -- Requires Business Confirmation
  rating_avg NUMERIC(3,2) NOT NULL DEFAULT 0, rating_count INT NOT NULL DEFAULT 0,
  search_vector tsvector GENERATED ALWAYS AS
    (to_tsvector('simple', coalesce(name,'') || ' ' || coalesce(description,''))) STORED,
  deleted_at TIMESTAMPTZ,
  version BIGINT NOT NULL DEFAULT 0, created_by VARCHAR(64), updated_by VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_products_cat_status ON products (category_id, status);
CREATE INDEX idx_products_brand ON products (brand_id);
CREATE INDEX idx_products_search ON products USING GIN (search_vector);
CREATE INDEX idx_products_name_trgm ON products USING GIN (name gin_trgm_ops);
CREATE INDEX idx_products_active ON products (created_at DESC) WHERE status = 'ACTIVE' AND deleted_at IS NULL;
CREATE TABLE product_variants (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  product_id UUID NOT NULL REFERENCES products(id),
  sku VARCHAR(50) NOT NULL UNIQUE,
  mrp BIGINT NOT NULL, price BIGINT NOT NULL,   -- paise
  tax_rate_bp INT NOT NULL DEFAULT 0,           -- basis points
  attributes JSONB NOT NULL DEFAULT '{}'::jsonb,
  status VARCHAR(15) NOT NULL DEFAULT 'ACTIVE',
  weight_g INT, deleted_at TIMESTAMPTZ,
  version BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_price_le_mrp CHECK (price <= mrp)
);
CREATE INDEX idx_variants_product ON product_variants (product_id);
CREATE TABLE product_images (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  product_id UUID NOT NULL REFERENCES products(id),
  variant_id UUID REFERENCES product_variants(id),
  s3_key VARCHAR(300) NOT NULL,
  content_type VARCHAR(30), size_bytes BIGINT, width INT, height INT,
  position INT NOT NULL DEFAULT 0, is_primary BOOLEAN NOT NULL DEFAULT false,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE product_attributes (
  id BIGSERIAL PRIMARY KEY,
  category_id BIGINT NOT NULL REFERENCES categories(id),
  name VARCHAR(60) NOT NULL, type VARCHAR(20) NOT NULL,
  filterable BOOLEAN NOT NULL DEFAULT false,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE product_attribute_values (
  id BIGSERIAL PRIMARY KEY,
  attribute_id BIGINT NOT NULL REFERENCES product_attributes(id),
  value VARCHAR(100) NOT NULL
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
