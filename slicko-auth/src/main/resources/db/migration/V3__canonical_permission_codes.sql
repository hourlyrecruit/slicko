-- V1 seeded colon-style permission codes (e.g. product:read). The services guard endpoints with the
-- dot-style catalogue documented in auth-service.md s4.3 (e.g. product.moderate), so no admin could
-- pass @PreAuthorize. Add the canonical codes and grant them to the staff roles.
-- Existing rows are untouched; only missing codes are inserted.

INSERT INTO permissions (id, code, description) VALUES
  (101, 'seller.review',     'Seller application review'),
  (102, 'seller.approve',    'Approve, reject, suspend and deactivate sellers'),
  (103, 'product.moderate',  'Product moderation'),
  (104, 'catalog.manage',    'Manage categories and brands'),
  (105, 'customer.read',     'Customer lookup'),
  (106, 'order.read.all',    'Order oversight'),
  (107, 'order.cancel.any',  'Admin cancellation'),
  (108, 'refund.approve',    'Approve refunds'),
  (109, 'commission.manage', 'Manage commission rules and adjustments'),
  (110, 'settlement.manage', 'Manage settlement batches'),
  (111, 'stock.adjust.any',  'Adjust stock across sellers'),
  (112, 'role.manage',       'Manage roles and admin assignment'),
  (113, 'audit.read',        'Audit review')
ON CONFLICT (id) DO NOTHING;

-- ADMIN (2) and SUPER_ADMIN (1) may operate every staff surface.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
  'seller.review', 'seller.approve', 'product.moderate', 'catalog.manage',
  'customer.read', 'order.read.all', 'order.cancel.any', 'refund.approve',
  'commission.manage', 'settlement.manage', 'stock.adjust.any',
  'role.manage', 'audit.read'
)
WHERE r.name IN ('ADMIN', 'SUPER_ADMIN')
ON CONFLICT DO NOTHING;

-- SUPPORT reads customers, orders and audit-adjacent data; it cannot decide or change money.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('customer.read', 'order.read.all')
WHERE r.name = 'SUPPORT'
ON CONFLICT DO NOTHING;
