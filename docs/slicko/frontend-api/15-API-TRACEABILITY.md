# 15 – API Traceability and Frontend Readiness

Status meanings:

- **READY** – the required APIs exist and the code path is consistent enough to build against.
- **PARTIALLY READY** – some APIs exist, but a dependency, permission or contract gap remains.
- **BLOCKED** – an essential API or dependency is missing or broken.

Checkout and payment read/verify were executed live in local stub payment mode (see the
checkout reason below). Other READY rows mean "verified by code inspection and build", not
"verified by a live request".

## Customer Portal

| Feature | Method | Gateway endpoint | Service | Role | Status |
|---|---|---|---|---|---|
| Register | POST | `/api/v1/auth/register` | auth | public | READY |
| Login | POST | `/api/v1/auth/login` | auth | public | READY |
| Refresh | POST | `/api/v1/auth/refresh` | auth | public | READY |
| Logout | POST | `/api/v1/auth/logout` | auth | any | READY |
| Forgot/reset password | POST | `/api/v1/auth/password/forgot`, `/reset` | auth | public | READY |
| Verify email | POST | `/api/v1/auth/verify/email` | auth | public | READY |
| Current user | GET | `/api/v1/auth/me` | auth | any | READY |
| Profile view/update | GET/PUT/PATCH | `/api/v1/users/me` | user | any | READY |
| Addresses | GET/POST/PUT/DELETE | `/api/v1/users/me/addresses/**` | user | any | READY |
| Product browse | GET | `/api/v1/products` | catalog | public | READY |
| Product detail | GET | `/api/v1/products/{id}`, `/slug/{slug}` | catalog | public | READY |
| Search | GET | `/api/v1/products/search` | catalog | public | READY |
| Categories / brands | GET | `/api/v1/categories`, `/brands` | catalog | public | READY |
| Cart | GET/POST/PUT/DELETE | `/api/v1/cart/**` | cart | any | PARTIALLY READY |
| Cart validation | POST | `/api/v1/cart/validate` | cart | any | PARTIALLY READY |
| Wishlist | GET/POST/DELETE | `/api/v1/wishlist/**` | cart | any | READY |
| Checkout | POST | `/api/v1/checkout` | order | CUSTOMER | READY |
| Payment status | GET | `/api/v1/payments/{paymentId}` | payment | owner | READY |
| Payment verification | POST | `/api/v1/payments/{paymentId}/verify` | payment | owner | READY |
| Order list | GET | `/api/v1/orders` | order | CUSTOMER | PARTIALLY READY |
| Order detail | GET | `/api/v1/orders/{orderId}` | order | CUSTOMER | PARTIALLY READY |
| Cancel order | POST | `/api/v1/orders/{orderId}/cancel` | order | CUSTOMER | PARTIALLY READY |
| Return request | POST | `/api/v1/orders/{orderId}/returns` | order | CUSTOMER | PARTIALLY READY |
| Shipping tracking | GET | `/api/v1/orders/{orderId}/tracking` | shipping | CUSTOMER | READY |
| Notifications | GET | `/api/v1/notifications/**` | notification | any | READY |
| Notification preferences | GET/PUT | `/api/v1/notification-preferences` | notification | any | READY |

Reasons:

- Cart: the cart works, but `validate` calls inventory with a response shape the service does
  not return.
- Checkout: verified live end to end in stub mode. `POST /api/v1/checkout` returns `201`
  `PAYMENT_PENDING`; verify returns `200 CAPTURED`; the order moves to `CONFIRMED`; inventory
  commits. A duplicate checkout with the same `Idempotency-Key` creates no second order. The
  replay returns the first snapshot, so its `status` stays `PAYMENT_PENDING` (see file 07).
- Payments: read/verify are proven live in stub mode. Real Razorpay credentials are not set,
  so the real gateway path is not proven.
- Orders: read/cancel/return controllers exist. The checkout reason above confirms orders can
  reach `CONFIRMED` after payment capture in stub mode; cancel/return flows were not exercised
  live.

## Seller Portal

| Feature | Method | Gateway endpoint | Service | Role | Status |
|---|---|---|---|---|---|
| Apply as seller | POST | `/api/v1/sellers/apply` | seller | any auth | READY |
| Withdraw application | POST | `/api/v1/sellers/me/application/withdraw` | seller | any auth | READY |
| Seller profile | GET/PUT | `/api/v1/sellers/me` | seller | any auth | READY |
| Documents | POST/GET/DELETE | `/api/v1/sellers/me/documents/**` | seller | any auth | READY |
| Product create/update/list | POST/PUT/GET | `/api/v1/seller/products/**` | catalog | SELLER | PARTIALLY READY |
| Product submit | POST | `/api/v1/seller/products/{id}/submit` | catalog | SELLER | READY |
| Variants | POST/GET/PUT/PATCH | `/api/v1/seller/products/{id}/variants/**` | catalog | SELLER | READY |
| Images | POST/GET/PATCH/PUT/DELETE | `/api/v1/seller/products/{id}/images/**` | catalog | SELLER | READY |
| Attributes | POST/GET/PUT/DELETE | `/api/v1/seller/products/{id}/attributes/**` | catalog | SELLER | READY |
| Inventory view | GET | `/api/v1/inventory/**` | inventory | SELLER | READY |
| Inventory adjust | POST | `/api/v1/inventory/adjustments` | inventory | SELLER | READY |
| Stock movements | GET | `/api/v1/inventory/movements/**` | inventory | SELLER | READY |
| Seller orders | GET | `/api/v1/seller-orders` | order | SELLER | PARTIALLY READY |
| Seller order status | PATCH | `/api/v1/seller-orders/{id}/status` | order | SELLER | PARTIALLY READY |
| Seller order cancel | POST | `/api/v1/seller-orders/{id}/cancel` | order | SELLER | PARTIALLY READY |
| Shipment list/detail | GET | `/api/v1/shipments`, `/shipments/{id}` | shipping | SELLER | READY |
| Create shipment | POST | `/api/v1/shipments` | shipping | SELLER | READY |
| Carrier update | PATCH | `/api/v1/shipments/{id}` | shipping | SELLER | READY |
| Dispatch | POST | `/api/v1/shipments/{id}/dispatch` | shipping | SELLER | READY |
| Tracking event | POST | `/api/v1/shipments/{id}/tracking` | shipping | SELLER | READY |
| Earnings summary | GET | `/api/v1/commissions/me` | commission | SELLER | READY |
| Earnings ledger | GET | `/api/v1/commissions/me/entries` | commission | SELLER | READY |
| Settlements | GET | `/api/v1/settlements/me` | commission | SELLER | READY |
| Notifications | GET | `/api/v1/notifications` | notification | SELLER | READY |
| Dashboard | – | – | – | – | MISSING |

Reasons:

- Inventory: `sellerId` and stock `productId` are UUIDs; reservations use public UUID ids.
  Internal reservation paths return the shared envelope; order-level release covers
  compensation. Stock create and lookup by catalog product work by `inventoryId` or by
  product + seller; there is no seller stock list endpoint.
- Seller orders: the `sellerId` claim bug is fixed (the order service now resolves the seller
  through the seller service), and order tests pass. Rows can only exist after checkout works.
- Catalogue: create/update works, but `POST` returns 200, not 201. Seller eligibility is checked
  through the seller service.
- Dashboard: no aggregate endpoint exists (revenue, pending orders, low stock). Build it from
  the order, commission and inventory lists, or add a backend endpoint.
- Commission/settlements read endpoints depend on Kafka events produced after orders are
  delivered.

## Admin Portal

| Feature | Method | Gateway endpoint | Service | Permission | Status |
|---|---|---|---|---|---|
| Admin login | POST | `/api/v1/auth/login` | auth | – | READY |
| Roles | GET/POST/PUT | `/api/v1/admin/roles`, `/users/{id}/roles` | auth | SUPER_ADMIN | READY |
| Seller approvals | GET/POST/PUT | `/api/v1/admin/sellers/**` | seller | `seller.review`, `seller.approve` | PARTIALLY READY |
| Seller management | POST | suspend/reinstate/deactivate | seller | `seller.approve` | PARTIALLY READY |
| Product moderation | GET/POST | `/api/v1/admin/products/**` | catalog | `product.moderate` | PARTIALLY READY |
| Catalog management | POST/PUT | `/api/v1/admin/categories/**`, `/brands/**` | catalog | `catalog.manage` | PARTIALLY READY |
| Attribute management | GET/POST/PUT | `/api/v1/admin/product-attributes/**` | catalog | `product.moderate` | PARTIALLY READY |
| Customer lookup | GET | `/api/v1/admin/customers/**` | user | `customer.read` | PARTIALLY READY |
| Order search/detail | GET | `/api/v1/admin/orders/**` | order | `order.read.all` | PARTIALLY READY |
| Cancellation queue | GET/POST | `/api/v1/admin/cancellation-requests/**` | order | `order.read.all`, `order.cancel.any` | PARTIALLY READY |
| Return queue | GET/POST | `/api/v1/admin/return-requests/**` | order | `order.read.all`, `order.cancel.any` | PARTIALLY READY |
| Payment search | GET | `/api/v1/admin/payments` | payment | `order.read.all` | PARTIALLY READY |
| Refunds | GET/POST | `/api/v1/admin/refunds`, `/admin/payments/{id}/refunds` | payment | `refund.approve` | PARTIALLY READY |
| Commission list/detail | GET | `/api/v1/admin/commissions/**` | commission | `commission.manage` | PARTIALLY READY |
| Commission rules | GET/POST/PUT | `/api/v1/admin/commission-rules/**` | commission | `commission.manage` | PARTIALLY READY |
| Adjustments | POST | `/api/v1/admin/commission-adjustments` | commission | `commission.manage` | PARTIALLY READY |
| Settlements | GET/POST | `/api/v1/admin/settlements/**` | commission | `settlement.manage` | PARTIALLY READY |
| Shipment oversight | GET/POST | `/api/v1/admin/shipments/**` | shipping | `order.read.all`, `order.cancel.any` | PARTIALLY READY |
| Pincode serviceability | GET/PUT | `/api/v1/admin/serviceable-pincodes/**` | shipping | `order.read.all`, `order.cancel.any` | PARTIALLY READY |
| Notification search | GET | `/api/v1/admin/notifications` | notification | `order.read.all` | PARTIALLY READY |
| Templates / resend | GET/PUT/POST | `/api/v1/admin/notification-templates/**`, resend | notification | SUPER_ADMIN | PARTIALLY READY |
| Audit log | – | – | auth | `audit.read` | MISSING |
| Reports / dashboard | – | – | – | – | MISSING |

Reason for PARTIALLY READY across admin: the endpoints exist, but they depend on canonical
dot-code permissions. `V3__canonical_permission_codes.sql` is applied to the local `auth_db`,
and a real ADMIN token was accepted by the seller review endpoint. On another database, check
that V3 ran; without it, every staff decision returns 403. Data also depends on the order flow,
whose reservation contract is fixed and verified end to end live in stub payment mode.

## Planned / not implemented

| Missing feature | Service | Impact |
|---|---|---|
| Audit log read API | auth | `audit.read` permission has no endpoint |
| Reports/dashboard aggregates | several | Admin portal must compose lists or wait |
| Seller dashboard | order/commission/inventory | No aggregate endpoint |
| File upload / pre-signed URL | none | Frontend must upload to storage first |
| Customer-initiated refund | payment | Only admin can create refunds |
| Return pickup scheduling | order/shipping | ReturnStatus values exist, no scheduling endpoint |
| Notification mark-as-read | notification | History is read-only |
| Coupon/discount | order | `discountPaise` is always 0 |
| Cash on delivery | payment/order | Not in MVP; only RAZORPAY |
| Admin order cancel action | order | No admin controller; only cancellation queue decisions |
| Permission CRUD | auth | Only role create and user role assignment |
| Scaffold catalog controllers | catalog | `/api/v1/productvariant`, `/api/v1/productimage` return a health string; not routed |
| Inventory stock list for a seller | inventory | No endpoint; only by `inventoryId` or UUID `productId` + seller |

## Accuracy audit notes

Every path in this pack was compared with the controller mappings. Three controller paths are
deliberately excluded from the frontend contract:

| Path | Reason |
|---|---|
| `/api/v1/dev/events/**` (commission) | `@Profile("local")` test helper, ADMIN only, no gateway route |
| `/api/v1/productvariant/health` (catalog) | Scaffold controller, no gateway route |
| `/api/v1/productimage/health` (catalog) | Scaffold controller, no gateway route |
| `/api/v1/webhooks/razorpay` | Razorpay only; never call from Angular |
| `/internal/v1/**` | Service-to-service only; gateway returns 404 |

Response-shape checks were done against the DTO records: order list and admin order queues
return a raw Spring `Page`; catalog seller variants/images/attributes and admin product
attributes return raw DTOs; shipping and notification lists return `PagedResponse`; all other
JSON endpoints use the common `{ data, meta }` envelope.

## Readiness summary

| Portal | Status | Can start now |
|---|---|---|
| Customer | PARTIALLY READY | Auth, profile, addresses, browse, product detail, cart UI, wishlist, notifications, tracking UI |
| Seller | PARTIALLY READY | Application, profile, documents, product/variant/image management, shipping, earnings/read screens |
| Admin | PARTIALLY READY | Login, seller review, product moderation, catalog, orders (read), commission rules, settlements, shipping oversight |
| Checkout | READY | Verified live in stub mode; see file 07 |
