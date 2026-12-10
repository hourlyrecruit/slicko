-- cart_db - baseline schema for slicko-cart
CREATE TABLE carts (
  id BIGSERIAL PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  customer_auth_user_id UUID NOT NULL,
  currency VARCHAR(3) NOT NULL DEFAULT 'INR',
  status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE',
  item_count INT NOT NULL DEFAULT 0,
  subtotal_paise BIGINT NOT NULL DEFAULT 0,
  last_validated_at TIMESTAMPTZ,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_carts_customer ON carts (customer_auth_user_id);

CREATE TABLE cart_items (
  id BIGSERIAL PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  cart_id BIGINT NOT NULL REFERENCES carts(id) ON DELETE CASCADE,
  sku VARCHAR(64) NOT NULL,
  product_id UUID NOT NULL,
  variant_id UUID,
  seller_id UUID NOT NULL,
  product_name_cached VARCHAR(200) NOT NULL,
  variant_name_cached VARCHAR(120),
  image_key_cached VARCHAR(512),
  unit_price_paise BIGINT NOT NULL,
  mrp_paise BIGINT,
  currency VARCHAR(3) NOT NULL DEFAULT 'INR',
  price_captured_at TIMESTAMPTZ NOT NULL,
  quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 10),
  availability_status VARCHAR(16) NOT NULL,
  validation_status VARCHAR(24) NOT NULL,
  added_at TIMESTAMPTZ NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  CONSTRAINT uq_cart_items_cart_sku UNIQUE (cart_id, sku)
);
CREATE INDEX ix_cart_items_seller ON cart_items (seller_id);
CREATE INDEX ix_cart_items_product ON cart_items (product_id);

CREATE TABLE wishlist_items (
  id BIGSERIAL PRIMARY KEY,
  public_id UUID NOT NULL UNIQUE,
  customer_auth_user_id UUID NOT NULL,
  sku VARCHAR(100) NOT NULL,
  note VARCHAR(500),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_wishlist_customer_sku UNIQUE (customer_auth_user_id, sku)
);
CREATE INDEX idx_wishlist_customer ON wishlist_items (customer_auth_user_id);

CREATE TABLE processed_events (
  event_id UUID PRIMARY KEY,
  consumer VARCHAR(100) NOT NULL,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);