# 13 — Payment Service Testing

## Service overview

The payment service creates Razorpay orders, verifies payments, receives Razorpay webhooks
and processes refunds. Locally it also has a **stub mode**: an in-memory fake Razorpay that
needs no keys and moves no money. Stub mode is off by default, local only, and refuses to
start under a `prod`/`production` profile.

- **Port:** 8088. **Base URL (direct):** `http://localhost:8088`
- **Swagger UI:** `http://localhost:8088/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8088/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/payments/**`, `/api/v1/admin/payments/**`, `/api/v1/admin/refunds/**`, `/api/v1/webhooks/razorpay`)

## Dependencies

- Postgres (payment database): `payments`, `payment_transactions`, `payment_webhook_events`, `refunds`. Migrations: `V1__init.sql`, `V2__payment_service_business_fields.sql`.
- Order service internal payment-context (verify confirms the order).
- Razorpay (real mode): keys `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`.
- Stub mode: `PAYMENT_GATEWAY_MODE=stub`. Stub key id `rzp_test_local_stub`; gateway order IDs are
  `order_<first 14 hex of sha256(key)>`, payment IDs `pay_<first 14 hex of sha256(gatewayOrderId)>`,
  signature = hex HmacSHA256(`gatewayOrderId|payId`, `local-stub-key-secret`), captured immediately.

## Authentication requirements

- Customer endpoints: authenticated customer (ownership enforced).
- Webhook: public at the edge, protected by Razorpay HMAC signature (`X-Razorpay-Signature`).
- Admin endpoints: `order.read.all` (payment list) and `refund.approve` (refund list/create).
- There is **no public create-payment endpoint**: payments are created by checkout through the
  internal API. DTO `PaymentRequests.Create` is internal-use only.

## Payment statuses

`CREATED`, `AUTHORIZED`, `CAPTURED`, `FAILED` (order-service mirror enum; payment service stores its own status strings — record actual values from responses).

---

## Refund lifecycle notes (verified 2026-12-11)

A refund can be created only for a payment in `CAPTURED` status. `PAYMENT-API-007` sends `Idempotency-Key` and now returns 422 when the header is missing (the controller marks it required). On success the refund row moves `PENDING -> PROCESSED` and the service publishes the `refund-completed` event to Kafka for the commission service. There is no separate response field that lists the payment status after a refund; check the payment detail endpoint for the current status.

## PAYMENT-API-001 — Get payment status (customer)

- **Method / endpoint:** `GET /api/v1/payments/{paymentId}`
- **Role / permission:** Authenticated customer (owner).
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `paymentId` (UUID from checkout `payment.paymentId`).
- **Preconditions:** ORDER-API-001 passed (PAYMENT_PENDING).
- **Expected status:** 200.
- **Expected response** (`PaymentResponses.Status`): `paymentId`, `orderId`, `gateway`, `gatewayOrderId`, `gatewayPaymentId`, `amountPaise`, `currency`, `status` (`CREATED` before verify), `method`, `capturedAt`, `refundedAmountPaise`.
- **Database verification:** `payments` row matches; `gatewayOrderId` equals stub order id.
- **Business outcome:** Baseline before verify. Poll this endpoint for live status after actions — do not rely on checkout replay snapshots.

Authorization: Customer B → 403/404. No token → 401.

## PAYMENT-API-002 — Verify payment (stub mode happy path)

- **Method / endpoint:** `POST /api/v1/payments/{paymentId}/verify`
- **Role / permission:** Authenticated customer (owner).
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`PaymentRequests.Verify`): razorpayOrderId pattern `^order_[A-Za-z0-9]+$` max 40; razorpayPaymentId pattern `^pay_[A-Za-z0-9]+$` max 40; razorpaySignature pattern `^[a-fA-F0-9]{64}$`:

```json
{
  "razorpayOrderId": "<gatewayOrderId-from-checkout>",
  "razorpayPaymentId": "<payId-derived-or-stub>",
  "razorpaySignature": "<64-hex-hmac>"
}
```

Stub recipe (local only):
- `payId = "pay_" + sha256hex(gatewayOrderId)[0:14]`
- `signature = hex(HmacSHA256(gatewayOrderId + "|" + payId, key="local-stub-key-secret"))`

- **Preconditions:** Stub mode ON; checkout done (ORDER-API-001); payment CREATED.
- **Steps:** Compute payId/signature (any HMAC tool or a few lines of script), send verify, then re-call PAYMENT-API-001 and ORDER-API-008.
- **Expected status:** 200.
- **Expected response** (`PaymentResponses.Verified`): `paymentId`, `status: CAPTURED`, `capturedAt` set.
- **Database verification:** payment `gatewayPaymentId` set, status captured; order `CONFIRMED`; reservation committed (inventory available stays down, reserved drops — see stock row before/after).
- **Business outcome:** Money captured (stub), order confirmed, seller can fulfil.

Negative: wrong signature → 400 `PAYMENT_SIGNATURE_INVALID`. Wrong payId format → 422. Verify another customer's payment → 403/404. Verify twice → second call rejected or idempotent success (record actual; duplicate verify must not double-confirm or double-count).

## PAYMENT-API-003 — Webhook (stub signature) — PENDING for full Razorpay shape

- **Method / endpoint:** `POST /api/v1/webhooks/razorpay`
- **Role / permission:** Public + valid signature header `X-Razorpay-Signature`.
- **Headers:** `Content-Type: application/json`, `X-Razorpay-Signature: <hex-hmac-of-raw-body>`
- **Body:** Razorpay event JSON (`event`, `payload.payment.entity.id`, `payload.payment.entity.order_id`, ...). In stub mode the verifier uses `local-stub-webhook-secret`.
- **Preconditions:** Stub mode; a CREATED payment.
- **Steps:** Sign the exact raw body bytes, POST once, POST the identical body again (duplicate webhook test).
- **Expected:** 200 both times; first call applies the event, duplicate is deduplicated (check `payment_webhook_events` — one processed row per event id/type). Final payment/order status consistent with PAYMENT-API-002 flow.
- **Negative:** bad signature → 400. Empty body → 400/422 (record actual).
- **Status marking:** mark **PENDING** until you have run it against the stub with a correctly signed payload; real Razorpay webhook shape is only proven with real credentials (none locally).

## PAYMENT-API-004 — Payment failure path

- **Method / endpoint:** `POST /api/v1/payments/{paymentId}/verify` with a wrong signature (simulates failed capture), plus webhook failure event if PAYMENT-API-003 is runnable.
- **Expected:** verify → 400 `PAYMENT_SIGNATURE_INVALID`; payment stays CREATED (not captured); order stays PAYMENT_PENDING until reservation expiry compensation (record actual timing/behavior).
- **Business outcome:** Failed payment never confirms an order. Cleanup: cancel the order (ORDER-API-009).

Note: there is no customer-facing "fail payment" API. Failure arrives via Razorpay/webhook in real mode (**PENDING** with real credentials).

## PAYMENT-API-005 — Admin list payments

- **Method / endpoint:** `GET /api/v1/admin/payments`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** filters/pagination per schema (response `PaymentResponses.Page`: `items`, `page`, `size`, `totalElements`).
- **Preconditions:** At least one payment exists.
- **Expected status:** 200; the captured payment from PAYMENT-API-002 appears once verified.
- **Authorization:** CUSTOMER → 403.

## PAYMENT-API-006 — Admin list refunds

- **Method / endpoint:** `GET /api/v1/admin/refunds`
- **Role / permission:** `refund.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200; empty list before any refund (`items: []`, `totalElements: 0`).
- **Authorization:** CUSTOMER → 403; admin without `refund.approve` → 403.

## PAYMENT-API-007 — Create refund (admin)

- **Method / endpoint:** `POST /api/v1/admin/payments/{paymentId}/refunds`
- **Role / permission:** `refund.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`, `Idempotency-Key: <unique-key>` (required)
- **Path variables:** `paymentId`.
- **Request body** (`PaymentRequests.Refund`): orderId required UUID; sellerOrderId optional UUID; amountPaise positive required; reasonCode required max 40; reason max 200 optional:

```json
{
  "orderId": "<order-uuid>",
  "sellerOrderId": "<seller-order-uuid>",
  "amountPaise": 10000,
  "reasonCode": "ORDER_CANCELLED",
  "reason": "Customer cancelled before dispatch"
}
```

- **Preconditions:** Payment CAPTURED (PAYMENT-API-002).
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`PaymentResponses.Refund`): `refundId`, `paymentId`, `amountPaise`, `status` (`processed` in stub mode), `gatewayRefundId` (`rfnd_<hash>` in stub), `processedAt`.
- **Database verification:** `refunds` row; payment `refundedAmountPaise` increased (PAYMENT-API-001); order refund status flows downstream.
- **Business outcome:** Money returned (stub: record only). Repeat with amount above captured → rejected (record actual).

Negative: CUSTOMER token → 403. Amount 0 → 422. Unknown payment → 404.

## Internal endpoints (not customer APIs)

- `POST /internal/v1/payments` (create; used by checkout saga)
- `GET /internal/v1/payments/{paymentId}`
- `GET /internal/v1/payments/by-order/{orderId}`
- `POST /internal/v1/payments/{paymentId}/refunds` (used by order cancellation flow)

Negative: customer JWT without internal token → 401.

## Cleanup

Refunds above revert test payments; otherwise delete local payment rows only after deleting refunds/webhook events (FK order). Never touch production payments.

## Known limitations

- Real Razorpay path is **PENDING**: no real keys are configured locally, so live capture/refund/webhook with Razorpay is unproven. Stub proves shapes and state flow only.
- No public payment-create API for the frontend (by design — checkout creates it).
- No partial-refund UI contract beyond the admin refund DTO above; full-vs-partial behavior must be recorded from PAYMENT-API-007 test runs.
- Stub guard: enabling stub under prod/production fails startup by design — do not try to bypass it.
