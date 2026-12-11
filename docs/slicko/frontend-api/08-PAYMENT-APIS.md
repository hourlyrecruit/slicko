# 08 – Payment APIs (`slicko-payment`)

Gateway routes:

| Pattern | Service |
|---|---|
| `/api/v1/payments/**`, `/api/v1/admin/refunds/**`, `/api/v1/admin/payments/**` | `lb://slicko-payment` |
| `/api/v1/webhooks/razorpay` | `lb://slicko-payment` (public, signature verified) |

## What the frontend does NOT do

- It does not create a payment. Checkout creates the Razorpay order through the payment service
  and returns `payment.checkoutKey` and `payment.gatewayOrderId`.
- It does not call the webhook.
- It does not call `/internal/v1/payments/**`.

## Frontend payment flow

1. `POST /api/v1/checkout` with `Idempotency-Key`.
2. Read `data.payment`: `paymentId`, `gatewayOrderId`, `checkoutKey`, `amountPaise`, `currency`.
3. Open Razorpay Checkout with `key = checkoutKey`, `order_id = gatewayOrderId`,
   `amount = amountPaise`, `currency`.
4. Razorpay returns `razorpay_order_id`, `razorpay_payment_id`, `razorpay_signature`.
5. `POST /api/v1/payments/{paymentId}/verify` with those three values.
6. Poll `GET /api/v1/payments/{paymentId}` or `GET /api/v1/orders/{orderId}` until the order
   is `CONFIRMED`. Do not use a checkout replay to read the status: it returns the original
   `PAYMENT_PENDING` snapshot (see file 07).

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | GET | `/api/v1/payments/{paymentId}` | Bearer | Owner or ADMIN |
| 2 | POST | `/api/v1/payments/{paymentId}/verify` | Bearer | Owner |
| 3 | GET | `/api/v1/admin/payments` | `order.read.all` | Search |
| 4 | GET | `/api/v1/admin/refunds` | `refund.approve` | Search |
| 5 | POST | `/api/v1/admin/payments/{paymentId}/refunds` | `refund.approve` | → 201 |
| 6 | POST | `/api/v1/webhooks/razorpay` | Public | Razorpay only |

---

## 1. Payment status

`GET /api/v1/payments/{paymentId}` → `200`:

```json
{
  "data": {
    "paymentId": "9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "gateway": "RAZORPAY",
    "gatewayOrderId": "order_Nq1AbC2dEf3",
    "gatewayPaymentId": "pay_Nq1AbC2dEf4",
    "amountPaise": 262395,
    "currency": "INR",
    "status": "CAPTURED",
    "method": "upi",
    "capturedAt": "2026-12-10T09:02:00Z",
    "refundedAmountPaise": 0
  },
  "meta": { "correlationId": "..." }
}
```

`status` ∈ `CREATED`, `AUTHORIZED`, `CAPTURED`, `FAILED`, `EXPIRED`.
`method` is the Razorpay method string or `null`.

If the caller has role `ADMIN`, any payment is readable; otherwise the payment must belong to
the caller. Statuses: `200`, `401`, `403`, `404`.

## 2. Verify payment

`POST /api/v1/payments/{paymentId}/verify`

```json
{
  "razorpayOrderId": "order_Nq1AbC2dEf3",
  "razorpayPaymentId": "pay_Nq1AbC2dEf4",
  "razorpaySignature": "9c1f0b7e5d3a...64-hex"
}
```

| Field | Rules |
|---|---|
| razorpayOrderId | `^order_[A-Za-z0-9]+$`, max 40 |
| razorpayPaymentId | `^pay_[A-Za-z0-9]+$`, max 40 |
| razorpaySignature | exactly 64 hex characters |

The service checks the HMAC signature, fetches the payment from Razorpay and compares order id,
amount and currency. On success it marks the payment `CAPTURED`, emits `PAYMENT_SUCCESSFUL` and
the order service confirms the order.

In local stub mode (`PAYMENT_GATEWAY_MODE=stub`, payment service only, never production), the
same verify call works with the stub ids and a signature made with the stub key secret. The
stub makes no network call and moves no money. The rest of the flow is unchanged.

Response `200`:

```json
{ "data": { "paymentId": "9f8e...", "status": "CAPTURED", "capturedAt": "2026-12-10T09:02:00Z" } }
```

Statuses: `200`, `400` (`PAYMENT_SIGNATURE_INVALID`), `403`, `404`, `409`, `503` (gateway down).

## 3–4. Admin search

`GET /api/v1/admin/payments?status=CAPTURED&orderId=&gatewayPaymentId=&page=0&size=25` →
envelope with a page object:

```json
{
  "data": {
    "items": [ { "paymentId": "...", "orderId": "...", "status": "CAPTURED", "amountPaise": 262395 } ],
    "page": 0,
    "size": 25,
    "totalElements": 1
  }
}
```

`status` must be one of `CREATED`, `AUTHORIZED`, `CAPTURED`, `FAILED`, `EXPIRED`.
`size` 1–100.

`GET /api/v1/admin/refunds?status=PROCESSED&orderId=&page=0&size=25` →
`{ data: { items: [refund], page, size, totalElements } }`.
`status` ∈ `INITIATED`, `PROCESSED`, `FAILED`.

Statuses: `200`, `403`, `422`.

## 5. Create refund (admin)

`POST /api/v1/admin/payments/{paymentId}/refunds` — `refund.approve`.
Header `Idempotency-Key`: optional but strongly recommended (1–64 chars).

```json
{
  "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "sellerOrderId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "amountPaise": 262395,
  "reasonCode": "CUSTOMER_RETURN",
  "reason": "Item returned in original condition"
}
```

`amountPaise` must be > 0 and cannot exceed the remaining captured balance.
The payment must be `CAPTURED` and belong to `orderId`.

Response `201`:

```json
{
  "data": {
    "refundId": "dd44...",
    "paymentId": "9f8e...",
    "amountPaise": 262395,
    "status": "INITIATED",
    "gatewayRefundId": "rfnd_Nq1AbC2dEf5",
    "processedAt": null
  }
}
```

`status` ∈ `INITIATED`, `PROCESSED`, `FAILED`. A failed gateway call returns `503` and the
refund row is kept as `FAILED` for automatic retry.

Statuses: `201`, `403`, `404`, `409`, `422`, `503`.

## 6. Webhook (backend only)

`POST /api/v1/webhooks/razorpay`.

Headers read: `X-Razorpay-Event-Id` (required, max 64), `X-Razorpay-Signature`.
Body: raw JSON, verified with `RAZORPAY_WEBHOOK_SECRET`.

Response `200` `{ "status": "accepted" }`. Invalid signature → `400`.
Duplicate event ids are stored once; only the first has effect. Events are processed
asynchronously by a poller: `payment.captured`, `payment.failed`, `refund.processed`,
`refund.failed`.

Never call this from Angular.

## Idempotency and retries

- Duplicate verify calls are safe; the second returns the current state.
- A second captured Razorpay payment for the same payment order opens a reconciliation case
  (`DUPLICATE_CAPTURE`) and is logged.
- Payment attempts per order are limited to 3.
- A payment order expires 15 minutes after creation; `CREATED` payments are marked `EXPIRED` by
  a scheduled job.
