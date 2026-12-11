# Slicko Backend Verification and Frontend Handover Report

Date: 2026-12-10 (checkout verification updated 2026-12-11)
Scope: 11 business services, Eureka, Gateway, common module, Docker Compose, frontend API pack.

Update 2026-12-11: secure service-to-service authentication was added (shared
`INTERNAL_SERVICE_TOKEN` on top of the forwarded customer JWT) and a local stub payment mode
(`PAYMENT_GATEWAY_MODE=stub`) was added. The full checkout was then run live end to end in stub
mode: checkout `201 PAYMENT_PENDING`, verify `200 CAPTURED`, order `CONFIRMED`, inventory
committed. A duplicate checkout with the same `Idempotency-Key` returned the original
`PAYMENT_PENDING` snapshot and created no second order (see file 07). The real Razorpay path
is still unproven because real credentials are not set. Rows below marked as historical keep
their original wording where they describe that earlier pass.

## A. Backend Verification Summary

### Services inspected

All 11 business services, `slicko-gateway`, `slicko-eureka`, `slicko-common`, `init`,
root `pom.xml`, `docker-compose.yml`, `.env.example`, and the architecture/service documents.

For each service: `pom.xml`, entry point, `application.yml`, controllers, DTOs, enums, security
configuration, exception handling, migrations, Kafka configuration, and tests.

### Build results

`mvn -B -DskipTests install` at the root: **BUILD SUCCESS** for all 15 modules
(common, eureka, gateway, 11 services, parent).

Individual builds run during fixes:

- `slicko-order` (`-am test`): BUILD SUCCESS, 5 tests pass.
- `slicko-gateway` (`-am install -DskipTests`): BUILD SUCCESS.
- `slicko-payment` (earlier in this work): BUILD SUCCESS, 4 tests pass.

### Test results

| Run | Result |
|---|---|
| `mvn -B -pl slicko-order -am test` | 5 tests, 0 failures |
| `mvn -B -pl slicko-auth -am test` | FAILED in test phase: Testcontainers could not find a Docker environment (environmental) |
| `AuthApplicationContextTest` | Passed (1 test) |
| `mvn -B -DskipTests install` | Passed |

The auth integration tests need Docker. Docker was not running on this machine during the
first verification, so they did not execute. Flyway V3 was later applied by starting the auth
service against the local `auth_db`, and the migration was verified by SQL and by decoding real
login tokens (section B, issues 2 and 6).

### Configuration findings

- Spring Boot 4.0.9, Spring Cloud 2025.1.4, Java 25, `springdoc` 3.0.0.
- 11 distinct databases; Flyway owns every schema; `ddl-auto: validate`.
- Ports are consistent: auth 8081 through notification 8091; gateway 8080; Eureka 8761.
- `JWKS_URI` is set for every service; each service re-validates JWTs.
- Kafka: one consumer group per service, manual ack, idempotent producers, outbox on auth,
  order, payment, seller, shipping, notification, inventory.
- Gateway route gaps were found and fixed (see B).
- Payment Razorpay credentials are environment-driven (fixed earlier in this work).

### Security findings

- JWT: RS256, issuer `slicko-auth`, audience `slicko`, 15-minute access token, rotating refresh
  tokens.
- Roles: `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.
- Services enforce ownership from the JWT subject; request bodies do not carry customer ids.
- **Critical (fixed and verified):** the auth DB seeded colon-style permissions (`product:read`)
  while services check dot-style codes (`product.moderate`, `seller.approve`, ...). V3 adds the
  13 canonical codes. It is now applied to the local `auth_db`, and a real ADMIN token carries
  all 13 codes.
- **High:** the order service read a `sellerId` JWT claim that auth never issues. Fixed.
- The gateway strips caller-identity headers; internal endpoints are denied at the edge and
  protected by `X-Caller-Service` allowlists and, for payment, a shared internal token.

### Database findings

- BIGINT identity keys, UUID public ids, paise integers and timestamptz are used in most
  services.
- Inventory `seller_id` was changed to `UUID` and reservations now use the documented UUID
  contract. Inventory stock `product_id` is still `BIGINT`, unlike the catalog product UUID.
- No cross-service foreign keys or database access were found.
- Applied migrations were not edited; the permission fix is a new `V3` file.

### Integration findings

- Eureka ids match gateway `lb://` targets.
- Gateway routes were missing for several admin paths and for notification preferences; fixed.
- Order → inventory reservation now matches the documented contract (UUID order, UUID seller,
  SKU lines). Commit and release use the per-line UUID reservation id. Unit tested; not run live.
- Order → inventory reservation request shape, id types and public reservation ids now align.
- Commission and shipping resolve seller identity through the seller service correctly.
- Catalog resolves seller identity through the seller service correctly.

## B. Issues and Fixes

| # | Issue | Service | Root cause | Fix | Regression |
|---|---|---|---|---|---|
| 1 | Seller order endpoints failed for every real token | order | `SellerOrderController` read `jwt.getClaimAsString("sellerId")`; auth never issues that claim | `SellerClient.sellerId(jwt)` resolves the seller from `/internal/v1/sellers/by-user/{id}/eligibility` with the caller's token; controller uses it | `mvn -pl slicko-order -am test` → 5 pass |
| 2 | All staff decisions returned 403 | auth | Seed migration V1 used colon codes; services check dot codes | New `V3__canonical_permission_codes.sql` inserts the 13 canonical permissions and grants them to ADMIN/SUPER_ADMIN/SUPPORT | Applied to local `auth_db` (v3, success). ADMIN login token has all 13 dot codes; `GET /api/v1/admin/sellers` with it returned 200 |
| 3 | Admin paths returned 404 at the gateway | gateway | No route for `/api/v1/admin/orders/**`, `/cancellation-requests`, `/return-requests`, `/admin/payments`, `/admin/commissions/**`, `/admin/commission-rules/**`, `/admin/commission-adjustments`, `/admin/settlements/**`, `/admin/shipments/**`, `/admin/serviceable-pincodes/**`, `/admin/notifications/**`, `/admin/notification-templates/**`, `/admin/product-attributes/**` | Added six explicit admin routes plus notification preferences | Gateway jar boots; YAML parsed; no route test |
| 4 | Razorpay secrets were hardcoded | payment | Literal values in `application.yml` | Use `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` / `RAZORPAY_WEBHOOK_SECRET` | Payment context test passes; no live gateway |
| 5 | Checkout could not reserve inventory | order + inventory | Different request shape and id types | Inventory now accepts the documented UUID request, stores UUID seller/order ids, and commits or releases by public reservation id; new `V2` migration | `ReservationServiceTest` → 4 pass; V2 later executed live (2026-12-11 stub checkout) |
| 6 | Seller login dropped the SELLER role | auth | `SellerEligibilityClient` called the seller internal endpoint with no `X-Caller-Service` header and no bearer token, so seller-service returned 401 and auth removed SELLER | Send `X-Caller-Service: auth-service` and a 60-second service token signed by auth | Live: seller login token has roles `CUSTOMER, SELLER`; `GET /api/v1/sellers/me` returned 200 |

### Issue 5 detail (fixed, not run live)

Inventory now accepts the request the order service sends:

```json
{ "orderId": "<UUID>", "ttlMinutes": 15,
  "lines": [ { "sellerId": "<UUID>", "sku": "SKU", "quantity": 1 } ] }
```

The `Idempotency-Key` header makes a retry safe. Each line gets a UUID `reservationId`, and the
order service calls `/reservations/{reservationId}/commit` or `/release`. `V2` adds the UUID
columns and the public id, and resets the old inventory rows because a BIGINT seller id cannot
be converted to a catalog UUID.

The new unit test covers reserve, commit, release and idempotent replay. It does not test
Postgres, Kafka or the HTTP call between order and inventory.

## C. Service-Wise Validation

| Module | Build | Tests | Status | Notes |
|---|---|---|---|---|
| slicko-auth | PASS | Context pass; integration tests blocked (Docker) | READY (local) | V3 applied to local DB; ADMIN and SELLER logins verified |
| slicko-user | PASS | No run in this pass | READY (code) | Profiles/addresses consistent |
| slicko-seller | PASS | Existing integration test uses mocked authority | READY (local) | Decisions work with a verified ADMIN token; eligibility called by auth |
| slicko-catalog | PASS | No run in this pass | PARTIAL | Public flows OK; raw DTO inconsistency |
| slicko-inventory | PASS | 4 unit tests pass (earlier); 5 stock-UUID unit tests + HTTP tests pass (2026-12-11) | PARTIAL | Reservation contract fixed; stock `productId` now UUID (V3); no seller stock list endpoint |
| slicko-cart | PASS | No run in this pass | PARTIAL | Validation depends on inventory |
| slicko-order | PASS | 5 pass (earlier); 19 pass in the 2026-12-11 full run | READY (checkout) | sellerId fixed; checkout verified live in stub mode |
| slicko-payment | PASS | 4 pass (earlier); 9 pass in the 2026-12-11 full run | PARTIAL | Read/verify proven live in stub mode; needs Razorpay keys for the real path |
| slicko-commission | PASS | No run in this pass | READY (code) | Grant fallback covers missing permissions |
| slicko-shipping | PASS | No run in this pass | READY (code) | Seller identity via seller service |
| slicko-notification | PASS | No run in this pass | READY (code) | Needs Kafka events to have data |
| slicko-eureka | PASS | – | READY | Config sane |
| slicko-gateway | PASS | No tests | READY (code) | New routes; boots |

## D. Integration Validation

| Item | Result |
|---|---|
| Eureka registration | Not tested live (Docker not available) |
| Gateway routing | Gateway boots and parses routes; no live service to route to |
| Database connectivity | Not tested live; Testcontainers failed for lack of Docker |
| Kafka | Not tested live |
| Redis | Not tested live; required by gateway rate limiter |
| Docker Compose | Not started; Docker unavailable |
| End-to-end workflows | Checkout and payment read/verify executed live in stub mode (2026-12-11); other workflows not exercised |
| Checkout | Verified live end to end in stub mode; replay returns the original `PAYMENT_PENDING` snapshot (see file 07) |
| Auth → seller identity (order) | Fixed; unit tests pass |
| Payment service health | Verified earlier: `/actuator/health` = UP |

No claim is made that the real Razorpay path passed; real credentials are not set. The
stub-mode checkout above was executed live.

## E. API Documentation Deliverables

Created under `docs/slicko/frontend-api/`:

- `README.md`
- `00-API-GUIDE.md`
- `01-AUTH-APIS.md`
- `02-CUSTOMER-APIS.md`
- `03-SELLER-APIS.md`
- `04-CATALOG-APIS.md`
- `05-INVENTORY-APIS.md`
- `06-CART-WISHLIST-APIS.md`
- `07-ORDER-CHECKOUT-APIS.md`
- `08-PAYMENT-APIS.md`
- `09-COMMISSION-SETTLEMENT-APIS.md`
- `10-SHIPPING-APIS.md`
- `11-NOTIFICATION-APIS.md`
- `12-ADMIN-APIS.md`
- `13-ROLE-PERMISSION-MATRIX.md`
- `14-FRONTEND-INTEGRATION-GUIDE.md`
- `15-API-TRACEABILITY.md`
- `openapi/README.md`
- `openapi/collect.sh`
- `REPORT.md` (this file)

## F. Frontend Readiness

| Portal | Readiness | Explanation |
|---|---|---|
| Customer | PARTIALLY READY | Auth, profile, addresses, catalog, product detail, cart, wishlist, notifications and tracking are implementable. Checkout is READY for frontend integration (verified live in stub mode; see file 07); the real Razorpay path still needs credentials. |
| Seller | PARTIALLY READY | Application, profile, documents, catalog management, shipping, earnings and settlement views are implementable. Inventory adjustment and movement screens work by `inventoryId`; stock create and lookup by catalog product now use the catalog UUID. Seller order screens can start; real orders now exist after stub checkout. |
| Admin | PARTIALLY READY | Seller review, moderation, catalog, order read, commission rules, settlements, shipping oversight and notification search are implementable. V3 is applied and ADMIN permissions are verified. Order data now flows from the verified stub checkout. |

## G. Remaining Blockers

1. **No seller stock list endpoint** – seller screens read stock by `inventoryId` or by UUID
   `productId` + seller. Create and lookup by catalog product work.
2. **Cart validation availability shape** – the cart expects a list envelope, inventory returns
   one object. Not changed in this pass.
3. **Docker test containers unavailable (historical)** – the auth integration tests did not run
   in the earlier pass; there was no E2E checkout and no Eureka/gateway routing test then.
   The 2026-12-11 run executed checkout live against the running stack in stub mode, and the
   inventory reservation flow test passes with Testcontainers.
4. **Razorpay credentials** – `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`,
   `RAZORPAY_WEBHOOK_SECRET` must be set for live payment tests. Until then only stub mode
   (`PAYMENT_GATEWAY_MODE=stub`, local only) is proven.
5. **`INTERNAL_SERVICE_TOKEN`** – must be set to the same 32+ character value on every service,
   otherwise internal service calls fail closed with 401. (Replaces the removed
   `PAYMENT_INTERNAL_TOKEN`.)
6. **File upload** – no upload or pre-signed URL API exists; storage must be provided.
7. **Missing features** – audit read, dashboards/reports, customer refunds, return pickup
   scheduling, notification read state, coupons, COD, admin order cancel action, permission CRUD.
8. **Response-shape inconsistencies** – order lists and several admin queues return raw Spring
   pages; catalog seller variant/image/attribute endpoints return raw DTOs.
9. **No live verification** of auth refresh/logout. Login with the new permission seed was verified.
10. **Unrouted dev/scaffold controllers** – `/api/v1/dev/events/**` (commission, local profile),
    `/api/v1/productvariant` and `/api/v1/productimage` (catalog scaffolds) have no gateway
    route. They are not frontend APIs and are excluded from the pack.

## H. Final Recommendation

The frontend team can start now, including checkout:

- Customer: authentication, profile, addresses, product browsing/detail/search, cart UI,
  wishlist, notifications, tracking UI, and checkout (file 07). Note the replay snapshot rule:
  a same-key retry returns the original `PAYMENT_PENDING` body; read the live order with
  `GET /api/v1/orders/{orderId}`.
- Seller: application, documents, profile, product/variant/image management, shipping
  operations, earnings and settlement views.
- Admin: login, seller review, product moderation, catalog management, order/queue read
  screens, commission rules, settlements, shipping oversight and notification search.

The reservation contract is fixed in code, covered by unit tests, and verified live in stub
mode against the running order and inventory services. Auth V3 is applied and both ADMIN and
SELLER login tokens are verified locally. Before real payment work, set Razorpay credentials
and re-run the section D checklist against the real gateway. Seller stock screens can use the
catalog UUID `productId` now. There is still no seller stock list endpoint.
