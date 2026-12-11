# 13 – Role and Permission Matrix

Roles that exist in the implementation (`slicko-auth` `RoleCode` and DB seeds):

`SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.

The JWT carries `roles[]` and `permissions[]`. Services map roles to `ROLE_<name>` and
permissions to the raw string. There are no other roles.

## Gateway rules

| Path | Rule |
|---|---|
| `OPTIONS /**` | permit all |
| `/actuator/health/**`, `/actuator/info`, `/actuator/prometheus`, `/fallback` | permit all |
| GET `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | permit all |
| POST `/api/v1/auth/register`, `/login`, `/refresh`, `/password/**`, `/verify/**` | permit all |
| POST `/api/v1/webhooks/razorpay` | permit all |
| `/api/v1/admin/**` | `SUPER_ADMIN`, `ADMIN`, `SUPPORT` |
| `/api/v1/seller/**` | `SELLER` |
| `/api/v1/inventory/**` | `SELLER`, `ADMIN` |
| `/internal/**` | deny all |
| everything else | authenticated |

## Role by endpoint group

| Area | Endpoint group | Public | CUSTOMER | SELLER | SUPPORT | ADMIN | SUPER_ADMIN |
|---|---|---|---|---|---|---|---|
| Auth | register, login, refresh, forgot, reset, verify email | yes | – | – | – | – | – |
| Auth | logout, logout-all, me, change password, resend verification | – | yes | yes | yes | yes | yes |
| Auth | admin roles | – | – | – | – | – | yes |
| Profile | `/api/v1/users/me`, addresses | – | yes | yes | yes | yes | yes |
| Customers | `/api/v1/admin/customers` | – | – | – | yes | yes | yes |
| Seller apply | `POST /api/v1/sellers/apply`, `/me/**` | – | yes | yes | yes | yes | yes |
| Seller admin read | `/api/v1/admin/sellers/**` GET | – | – | – | – | `seller.review` or `seller.approve` | same |
| Seller decisions | approve/reject/suspend/reinstate/deactivate, document review | – | – | – | – | `seller.approve` | `seller.approve` |
| Catalog public | products, categories, brands GET | yes | yes | yes | yes | yes | yes |
| Catalog seller | `/api/v1/seller/products/**` | – | – | yes + seller service eligibility | – | – | – |
| Catalog moderation | `/api/v1/admin/products/**` | – | – | – | – | `product.moderate` | `product.moderate` |
| Catalog taxonomy | `/api/v1/admin/categories/**`, `/brands/**` | – | – | – | – | `catalog.manage` | `catalog.manage` |
| Catalog attributes | `/api/v1/admin/product-attributes/**` | – | – | – | – | `product.moderate` | `product.moderate` |
| Inventory | `/api/v1/inventory/**` | – | – | yes | – | yes | yes |
| Cart / wishlist | `/api/v1/cart/**`, `/wishlist/**` | – | yes | yes | yes | yes | yes |
| Checkout | `POST /api/v1/checkout` | – | yes | – | – | – | – |
| Orders | `/api/v1/orders/**` | – | yes | – | – | – | – |
| Seller orders | `/api/v1/seller-orders/**` | – | – | yes | – | – | – |
| Orders admin | `/api/v1/admin/orders/**`, cancellation/return queues | – | – | – | read with `order.read.all` | read `order.read.all`, decide `order.cancel.any` | same |
| Payments | `/api/v1/payments/{id}`, `/verify` | – | yes (owner) | yes (owner) | yes (owner) | yes (any payment) | yes |
| Payments admin | `/api/v1/admin/payments`, `/api/v1/admin/refunds` | – | – | – | – | `order.read.all` / `refund.approve` | same |
| Commission seller | `/api/v1/commissions/me/**`, `/settlements/me` | – | – | `ROLE_SELLER` | – | – | – |
| Commission admin | `/api/v1/admin/commissions/**`, `/commission-rules/**` | – | – | – | – | `commission.manage` or role ADMIN/SUPER_ADMIN | yes |
| Settlements admin | `/api/v1/admin/settlements/**` | – | – | – | – | `settlement.manage` or role ADMIN/SUPER_ADMIN | yes |
| Shipping seller | `/api/v1/shipments/**` | – | – | yes (owner) | – | yes / SUPER_ADMIN | yes |
| Shipping customer | `/api/v1/orders/{orderId}/tracking` | – | yes (owner) | – | yes | yes | yes |
| Shipping admin | `/api/v1/admin/shipments/**`, `/serviceable-pincodes/**` | – | – | – | – | `order.read.all` / `order.cancel.any` | same |
| Notifications | `/api/v1/notifications/**`, `/notification-preferences` | – | yes | yes | yes | yes | yes |
| Notifications admin | `/api/v1/admin/notifications` | – | – | – | read `order.read.all` | same | same |
| Templates / resend | `/api/v1/admin/notification-templates/**`, resend | – | – | – | – | – | `ROLE_SUPER_ADMIN` |
| Webhooks | `/api/v1/webhooks/razorpay` | yes (Razorpay) | – | – | – | – | – |
| Internal | `/internal/**` | – | – | – | – | – | – |

## Ownership rules

| Resource | Rule |
|---|---|
| Profile | `sub` is the user; no user id in the path |
| Addresses | Address must belong to the caller's customer profile |
| Cart / wishlist | Cart keyed by `sub` |
| Orders (customer) | `order.customerAuthUserId == sub` |
| Order cancel / return | Order must belong to `sub`; seller order must belong to the order |
| Seller orders | Seller id resolved from the seller service; only that seller's rows |
| Products (seller) | Seller resolver must own the product |
| Variants / images / attributes | Product must belong to the resolver's seller |
| Payments | `payment.customerAuthUserId == sub`, except ADMIN |
| Shipments (seller) | Shipment seller must equal the resolved seller |
| Tracking (customer) | Order must belong to `sub` for CUSTOMER |
| Commissions / settlements (seller) | Seller id resolved from `sellerService` |

## Permission source

The auth DB seeds colon-style codes in V1 (`product:read`, `refund:approve`, ...) and the
canonical dot-style codes in V3 (`product.moderate`, `refund.approve`, ...). Services check the
dot-style codes. V3 is applied to the local `auth_db`. An ADMIN token carries all 13 dot codes;
SUPPORT carries 2 (`customer.read`, `order.read.all`); SELLER carries none of them, because
seller endpoints check `ROLE_SELLER`.
