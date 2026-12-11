# Slicko Frontend API Documentation

This folder is the handover pack for the three Angular portals:

- Customer Portal (`http://localhost:4200`)
- Seller Portal (`http://localhost:4201`)
- Admin Portal (`http://localhost:4202`)

Every endpoint below was read from the running code: controllers, DTO records, security
configuration and the API Gateway routes. Do not add headers, fields or endpoints that are not
listed here.

## Files

| File | Content |
|---|---|
| [00-API-GUIDE.md](00-API-GUIDE.md) | Base URL, envelope, errors, pagination, headers, rate limits |
| [01-AUTH-APIS.md](01-AUTH-APIS.md) | Register, login, refresh, logout, password, email verification, roles |
| [02-CUSTOMER-APIS.md](02-CUSTOMER-APIS.md) | Profile and delivery addresses |
| [03-SELLER-APIS.md](03-SELLER-APIS.md) | Seller application, documents, profile, admin decisions |
| [04-CATALOG-APIS.md](04-CATALOG-APIS.md) | Products, categories, brands, variants, images, moderation |
| [05-INVENTORY-APIS.md](05-INVENTORY-APIS.md) | Stock, adjustments, movements, availability |
| [06-CART-WISHLIST-APIS.md](06-CART-WISHLIST-APIS.md) | Cart and wishlist |
| [07-ORDER-CHECKOUT-APIS.md](07-ORDER-CHECKOUT-APIS.md) | Checkout, orders, cancellations, returns |
| [08-PAYMENT-APIS.md](08-PAYMENT-APIS.md) | Payment status, verification, refunds, webhooks |
| [09-COMMISSION-SETTLEMENT-APIS.md](09-COMMISSION-SETTLEMENT-APIS.md) | Seller earnings, commission rules, settlements |
| [10-SHIPPING-APIS.md](10-SHIPPING-APIS.md) | Shipments, tracking, serviceable pincodes |
| [11-NOTIFICATION-APIS.md](11-NOTIFICATION-APIS.md) | Notification history, preferences, templates |
| [12-ADMIN-APIS.md](12-ADMIN-APIS.md) | Admin-only operations in one place |
| [13-ROLE-PERMISSION-MATRIX.md](13-ROLE-PERMISSION-MATRIX.md) | Role and permission access per endpoint |
| [14-FRONTEND-INTEGRATION-GUIDE.md](14-FRONTEND-INTEGRATION-GUIDE.md) | Angular services, interceptors, guards |
| [15-API-TRACEABILITY.md](15-API-TRACEABILITY.md) | Feature-to-endpoint matrix and readiness |
| [openapi/README.md](openapi/README.md) | How to collect the live OpenAPI documents |

## Read this first

1. All traffic goes through the gateway at `http://localhost:8080`. Services are not called directly.
2. Send `Authorization: Bearer <accessToken>` on every protected call.
3. `POST /api/v1/checkout` requires `Idempotency-Key`.
4. Money is always an integer in paise (`amountPaise`, `*Paise`). Do not use floats.
5. Timestamps are ISO-8601 UTC (`Instant` / `OffsetDateTime`).
6. Public identifiers are UUID strings, including the inventory stock `productId`
   (the catalog product UUID, see file 05).

## Known blockers

See [15-API-TRACEABILITY.md](15-API-TRACEABILITY.md) and `docs/slicko/frontend-api/REPORT.md`
for the list of modules that are READY, PARTIALLY READY or BLOCKED. The inventory reservation
contract and public reservation ids were fixed, and end-to-end checkout is verified live in
local stub payment mode (`PAYMENT_GATEWAY_MODE=stub`): checkout `201 PAYMENT_PENDING`,
verify `200 CAPTURED`, order `CONFIRMED`, inventory committed. A duplicate checkout with the
same `Idempotency-Key` returns the original `PAYMENT_PENDING` snapshot and creates no second
order (see file 07). Seller stock `productId` now uses the catalog UUID, so stock create and
lookup by catalog product work (see file 05). Real Razorpay credentials are not set, so the real gateway path is not
proven. Inventory stock paths still use a `Long` product id that does not match catalog UUIDs.
