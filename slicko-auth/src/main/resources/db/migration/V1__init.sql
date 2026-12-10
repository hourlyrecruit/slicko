-- auth_db - baseline schema for slicko-auth (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE users (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  email VARCHAR(255) NOT NULL UNIQUE,
  mobile VARCHAR(20) UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',   -- PENDING, ACTIVE, DEACTIVATED, LOCKED
  email_verified BOOLEAN NOT NULL DEFAULT false,
  mobile_verified BOOLEAN NOT NULL DEFAULT false,
  failed_attempts INT NOT NULL DEFAULT 0,
  locked_until TIMESTAMPTZ,
  last_login_at TIMESTAMPTZ,
  token_version BIGINT NOT NULL DEFAULT 0,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_status ON users (status);

CREATE TABLE roles (id INTEGER PRIMARY KEY, name VARCHAR(30) NOT NULL UNIQUE);
CREATE TABLE permissions (id INT PRIMARY KEY, code VARCHAR(60) NOT NULL UNIQUE, description VARCHAR(200));
CREATE TABLE user_roles (
  user_id UUID NOT NULL REFERENCES users(id),
  role_id INTEGER NOT NULL REFERENCES roles(id),
  granted_by UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, role_id)
);
CREATE TABLE role_permissions (
  role_id INTEGER NOT NULL REFERENCES roles(id),
  permission_id INT NOT NULL REFERENCES permissions(id),
  PRIMARY KEY (role_id, permission_id)
);
CREATE TABLE refresh_tokens (
  id UUID PRIMARY KEY,                       -- jti
  user_id UUID NOT NULL REFERENCES users(id),
  token_hash VARCHAR(64) NOT NULL UNIQUE,       -- SHA-256 of token
  family_id UUID NOT NULL,
  expires_at TIMESTAMPTZ NOT NULL,
  revoked_at TIMESTAMPTZ,
  replaced_by UUID,
  user_agent VARCHAR(300),
  ip VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_rt_user ON refresh_tokens (user_id);
CREATE INDEX idx_rt_family ON refresh_tokens (family_id);
CREATE INDEX idx_rt_expires ON refresh_tokens (expires_at);
CREATE TABLE password_reset_tokens (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES users(id),
  token_hash VARCHAR(64) NOT NULL UNIQUE,
  expires_at TIMESTAMPTZ NOT NULL,             -- 15-30 min (Proposed)
  used_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE verification_tokens (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES users(id),
  type VARCHAR(10) NOT NULL,                   -- EMAIL or MOBILE
  token_hash VARCHAR(64) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  expires_at TIMESTAMPTZ NOT NULL,
  verified_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- FR-ADM-01 audit log (location Proposed: Auth owns security audit; revisit if a dedicated service is added)
CREATE TABLE audit_logs (
  id BIGSERIAL PRIMARY KEY,
  actor_id UUID, actor_role VARCHAR(30),
  action VARCHAR(80) NOT NULL,
  resource_type VARCHAR(60), resource_id VARCHAR(64),
  ip VARCHAR(64), details JSONB,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_actor ON audit_logs (actor_id, created_at DESC);

-- Seed: PROPOSED permission matrix (PDF s10). Requires Business Confirmation.
INSERT INTO roles(id,name) VALUES (1,'SUPER_ADMIN'),(2,'ADMIN'),(3,'SUPPORT'),(4,'CUSTOMER');
INSERT INTO permissions(id,code,description) VALUES
 (1,'user:create-admin','Create admin accounts'),(2,'role:manage','Manage roles/permissions'),
 (3,'product:read','Read catalogue'),(4,'product:write','Write catalogue'),
 (5,'inventory:adjust','Adjust stock'),(6,'order:read-all','Read all orders'),
 (7,'order:update-status','Update order status'),(8,'payment:read','Read payments'),
 (9,'refund:approve','Approve refunds'),(10,'coupon:write','Manage coupons'),
 (11,'review:moderate','Moderate reviews'),(12,'report:read','Read reports'),
 (13,'audit:read','Read audit logs'),(14,'config:manage','Manage system config'),
 (15,'ticket:handle','Handle support tickets');
INSERT INTO role_permissions SELECT 1, id FROM permissions;
INSERT INTO role_permissions SELECT 2, id FROM permissions WHERE code NOT IN ('user:create-admin','role:manage','config:manage');
INSERT INTO role_permissions SELECT 3, id FROM permissions WHERE code IN ('product:read','order:read-all','order:update-status','payment:read','review:moderate','ticket:handle');
INSERT INTO role_permissions SELECT 4, id FROM permissions WHERE code IN ('product:read');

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
