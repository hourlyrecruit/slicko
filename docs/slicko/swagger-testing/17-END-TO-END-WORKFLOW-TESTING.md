# 17 — End-to-End Workflow Testing

Run workflows in order. Each workflow lists the APIs, the sequence, expected state changes and
verification points. IDs flow from one step to the next — copy them from responses, never guess.

Prerequisites for all workflows: stack up ([02-ENVIRONMENT-AND-SERVICE-SETUP](02-ENVIRONMENT-AND-SERVICE-SETUP.md)),
`INTERNAL_SERVICE_TOKEN` set (32+ chars), payment stub mode ON for local runs.

---

## WF-1 — Customer registration to first login

1. `POST /api/v1/auth/register` (AUTH-API-001) → 201, save `userId`, tokens.
2. `POST /api/v1/auth/verify/email` (AUTH-API-010) with the token from the verification mail → `emailVerified` true on `/me`. The token is not readable from the DB (only its hash is stored) or from the logs, so this step needs a working mail sender.
3. `POST /api/v1/auth/login` (AUTH-API-002) → fresh pair.
4. `GET /api/v1/users/me` (USER-API-001) → profile exists (or create via USER-API-002).
5. `POST /api/v1/users/me/addresses` (USER-API-005) with `makeDefault: true` → save `addressId`.

**States:** user PENDING→ACTIVE handling per code (record actual), profile present, one default address.
**Verify:** `/auth/me` roles = [CUSTOMER]; DB rows in `users`, `customer_profiles`, `customer_addresses`.

## WF-2 — Seller application to approval

1. Register seller user (WF-1 steps 1–3 with a second email).
2. `POST /api/v1/sellers/apply` (SELLER-API-001) → `sellerId`, `applicationId`, PENDING_APPROVAL.
3. `POST /api/v1/sellers/me/documents` (SELLER-API-005) → PENDING document.
4. Admin: `PUT .../documents/{id}/review` VERIFIED (SELLER-API-012).
5. Admin: `POST /api/v1/admin/sellers/{sellerId}/approve` (SELLER-API-013) → APPROVED.
6. Seller re-login → `GET /api/v1/auth/me` roles contain SELLER; eligibility internal returns eligible.

**States:** application PENDING_APPROVAL → APPROVED; seller PENDING_APPROVAL → APPROVED; history rows at each step.
**Verify:** SELLER-API-018 history shows the full chain with actor roles.

Reject path (parallel account): SELLER-API-014 → REJECTED with reason code; checkout with this sellerId must fail (ORDER-API-005).

## WF-3 — Seller product creation to ACTIVE

1. Admin: category (CATALOG-API-005) + brand (CATALOG-API-007) + attribute (CATALOG-API-034).
2. Seller: `POST /api/v1/seller/products` (CATALOG-API-013) → DRAFT, save `productId`.
3. Seller: variant `STUB-SKU-RED`, price 10000, INR, default (CATALOG-API-019).
4. Seller: image (CATALOG-API-025) + attribute value (CATALOG-API-030) — optional polish.
5. Seller: submit (CATALOG-API-017) → PENDING_APPROVAL.
6. Admin: approve (CATALOG-API-041) → ACTIVE.
7. Public: `GET /api/v1/products/{id}` (CATALOG-API-010) and list (CATALOG-API-009) show it.

**States:** DRAFT → PENDING_APPROVAL → ACTIVE; moderation history rows (CATALOG-API-044).
**Verify:** public detail `minPricePaise` = 10000; only ACTIVE variants listed.

## WF-4 — Inventory initialization

1. Seller: `POST /api/v1/inventory` (INVENTORY-API-001) with product UUID + seller UUID + SKU, qty 10 → save inventory `id`.
2. `GET /api/v1/inventory/availability?productId&sellerId&quantity=1` (INVENTORY-API-004) → `available: true`, availableQuantity 10.
3. Movements list (INVENTORY-API-006) shows the opening movement.

**States:** total 10 / reserved 0 / available 10.

## WF-5 — Cart to checkout (single seller)

1. Customer: `POST /api/v1/cart/items` (CART-API-002) qty 1.
2. `POST /api/v1/cart/validate` (CART-API-006) → `checkoutAllowed: true`.
3. `POST /api/v1/checkout` (ORDER-API-001) fresh `Idempotency-Key` → 201 PAYMENT_PENDING; save order/payment IDs.
4. `GET /api/v1/orders/{orderId}` (ORDER-API-008) → PAYMENT_PENDING, amounts match.
5. Inventory: available 9 / reserved 1.

**States:** order PAYMENT_PENDING; saga at AWAITING_PAYMENT; reservation RESERVED with TTL.
**Verify:** one order row; one seller order; stock moved exactly once.

## WF-6 — Payment success to CONFIRMED

1. Compute stub payId + HMAC signature (PAYMENT-API-002 recipe).
2. `POST /api/v1/payments/{paymentId}/verify` → 200 CAPTURED.
3. `GET /api/v1/payments/{paymentId}` (PAYMENT-API-001) → CAPTURED, capturedAt set.
4. `GET /api/v1/orders/{orderId}` → CONFIRMED, confirmedAt set.
5. Inventory: reserved 0 (committed), available 9, total 10. Reservation status COMMITTED.
6. Seller: `GET /api/v1/seller-orders/{sellerOrderId}` (ORDER-API-012) → CONFIRMED.

**Failure variant:** wrong signature → 400 `PAYMENT_SIGNATURE_INVALID`; order stays PAYMENT_PENDING; stock stays reserved until expiry/cancel.

## WF-7 — Multi-seller checkout

1. Second approved seller + ACTIVE product/SKU + stock (repeat WF-2..WF-4).
2. Checkout with two lines, different sellerIds (ORDER-API-004) → one parent order, two seller orders.
3. Pay + verify once (single payment for the parent order).
4. Each seller sees only own seller order (ORDER-API-011/012 both accounts).

**Verify:** parent amounts = sum of seller orders; both reservations held; one payment row.

## WF-8 — Commission calculation

1. Admin: GLOBAL rule 500 bps (COMMISSION-API-001) — or rely on the real event from WF-6.
2. After order CONFIRMED: seller `GET /api/v1/commissions/me` (COMMISSION-API-006) → lifetime gross/commission reflect the order (5% of base).
3. Admin `GET /api/v1/admin/commissions/{sellerOrderId}` (COMMISSION-API-009) → `ruleSnapshot` shows the matched rule.
4. Entries (COMMISSION-API-007) show SALE + COMMISSION.

Isolated variant: dev events COMMISSION-API-005/010/011/012 with fresh UUIDs (direct service only).

## WF-9 — Shipment creation to delivery + tracking

1. Seller: `PATCH seller-orders status PROCESSING → PACKED` (ORDER-API-013).
2. Seller: `POST /api/v1/shipments` (SHIPPING-API-001) → CREATED.
3. Seller: dispatch (SHIPPING-API-005) → PICKED_UP; tracking IN_TRANSIT (SHIPPING-API-006), OUT_FOR_DELIVERY, DELIVERED (SHIPPING-API-007).
4. Customer: `GET /api/v1/orders/{orderId}/tracking` (SHIPPING-API-008) → timeline matches.
5. Order/seller-order statuses advance (ORDER-API-008 re-check).

**States:** shipment CREATED → PICKED_UP → IN_TRANSIT → OUT_FOR_DELIVERY → DELIVERED; deliveredAt set.
**Verify:** tracking rows + history rows count matches events sent.

## WF-10 — Notifications generated

After WF-6/WF-9 steps, as customer: `GET /api/v1/notifications` (NOTIFICATION-API-001) → confirmation + shipping emails listed with template codes. Check `delivery_attempts` in DB for statuses. Preference-off variant: turn off orderUpdates (NOTIFICATION-API-004), trigger another event, observe skipReason.

## WF-11 — Cancellation and refund

1. Fresh checkout → verify payment (CONFIRMED) on a **separate** test order.
2. Customer cancel (ORDER-API-009) → cancellation REQUESTED (or direct cancel per code — record actual).
3. Admin decide APPROVE (ORDER-API-017) → seller order CANCELLED, reservation released/committed-stock restored per code, refund pending.
4. Admin refund (PAYMENT-API-007) → refund processed (stub), payment refundedAmountPaise updated.
5. Commission reversal: seller summary drops (COMMISSION-API-006; real event or dev-event variant COMMISSION-API-011).
6. Customer notification present (WF-10 checks).

Unpaid variant: cancel while PAYMENT_PENDING → no money moved, reservation released immediately, inventory available restored.

## WF-12 — Settlement lifecycle

1. Delivered order earnings eligible (WF-8 + COMMISSION-API-012 real/dev path).
2. Admin create settlement (COMMISSION-API-014) → DRAFT with items snapshot.
3. Submit (COMMISSION-API-017) → PENDING_REVIEW. Approve (COMMISSION-API-018) → APPROVED.
4. Mark paid (COMMISSION-API-019) with reference → PAID.
5. Seller: `GET /api/v1/settlements/me` (COMMISSION-API-023) + summary settledPaise increased.
6. Variants on throwaway settlements: cancel (COMMISSION-API-020), return (COMMISSION-API-021), fail (COMMISSION-API-022) — each on its own settlement.

## WF-13 — Idempotency and compensation drills

1. Replay same key/body (ORDER-API-002): same IDs, stock reserved once.
2. Same key/different body (ORDER-API-003): 409 CONFLICT, nothing created.
3. Insufficient stock failure (ORDER-API-006): error stored; after restock the same key still replays the error; new key succeeds.
4. Multi-seller partial failure (ORDER-API-004 variant): seller-2 out of stock → whole checkout fails, seller-1 reservation released, saga COMPENSATED (check `saga_state`).
5. Duplicate webhook (PAYMENT-API-003): identical signed body twice → one processed event.

## Cleanup order after workflows

Refunds/cancels first (release reservations), then settlements cancelled, rules deactivated, templates/preferences restored, products deactivated/deleted, stock rows deleted (DB, local only), test users deleted (DB, local only). See per-service cleanup notes.
