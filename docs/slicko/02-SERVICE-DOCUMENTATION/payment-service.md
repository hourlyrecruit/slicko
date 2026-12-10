# Payment Management Service

**Service:** `payment-service` · **Database:** `payment_db` · **Port (local):** 8088

**Purpose:** own the platform's money state — Razorpay orders, payment attempts, verified webhooks and refunds. It is the only service that may claim a payment succeeded.

**Related:** [order-service](order-service.md) · [commission-service](commission-service.md) · [integration workflows](../04-INTEGRATION/integration-workflows.md) · [admin portal](../05-FRONTEND/admin-portal.md)

## Table of contents

1. [Service overview](#1-service-overview)
2. [Functional requirements](#2-functional-requirements)
3. [Internal module structure](#3-internal-module-structure)
4. [Database design](#4-database-design)
5. [Entity relationship diagram](#5-entity-relationship-diagram)
6. [API documentation](#6-api-documentation)
7. [Kafka events](#7-kafka-events)
8. [Service communication](#8-service-communication)
9. [Security](#9-security)
10. [Business workflows and state transitions](#10-business-workflows-and-state-transitions)
11. [Testing strategy](#11-testing-strategy)

---

## 1. Service overview

### 1.1 Business purpose

Collect the whole customer payment on behalf of the marketplace, prove that it happened, and return money when an order is cancelled or returned — with an audit trail strong enough to reconcile against the gateway.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Gateway orders | Create a Razorpay order for the parent order total |
| Payment attempts | Record every gateway interaction with a redacted payload |
| Checkout verification | Verify the checkout signature server-side before trusting it |
| Webhooks | Verify the raw-body signature, persist before acknowledging, deduplicate by gateway event ID |
| Payment status | Own `CREATED` → `CAPTURED` / `FAILED` / `EXPIRED` |
| Refunds | Initiate full or partial refunds, track attempts, publish outcomes |
| Reconciliation | Detect payments captured without a confirmed order, and refunds that never completed |
| COD exclusion | There is no cash-on-delivery payment method anywhere in this service |

### 1.3 Scope

Included: Razorpay order creation, verification, webhooks, payment state, refunds, transaction log.

Excluded: order totals and snapshots (Order), seller commission and settlement (Commission), payout to sellers (`Not in MVP Scope`), multiple payment methods in one order (`Not in MVP Scope`: one payment per parent order), saved cards and recurring payments (`Not in MVP Scope`), COD (disabled by business decision).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Order | Amount, currency and state for a payment |
| Depends on | Razorpay | Gateway order, capture, refunds, webhook delivery |
| Depended on by | Order | Verified payment and refund outcomes |
| Depended on by | Commission | Payment context for accrual |
| Depended on by | Notification | Payment and refund emails |

## 2. Functional requirements

### F-PAY-01 — Create a payment

| Aspect | Detail |
|---|---|
| Description | Create a Razorpay order for a payable parent order and persist a local payment record |
| Actors | Order Service (internal) |
| Preconditions | Order exists, status `PAYMENT_PENDING` or `INVENTORY_RESERVED`, amount > 0, `Idempotency-Key` present |
| Main workflow | Fetch payment context from Order → deduplicate by idempotency key → call Razorpay create order → insert `payments` (`CREATED`) → insert `payment_transactions` (`CREATE_ORDER`, success) → commit with outbox `PAYMENT_INITIATED` → return gateway order ID and checkout key |
| Validation | Amount matches the order total exactly; currency `INR`; no existing active payment for the order `Proposed` (one payment per order) |
| Outcome | `201` with `paymentId`, `gatewayOrderId`, `amountPaise`, `currency`, `checkoutKey` |
| Failures | Order not payable → `409 ORDER_NOT_PAYABLE`; gateway error → `503 GATEWAY_UNAVAILABLE` with no local payment row; duplicate key with the same body → `200` replay |
| Business rules | The gateway order is created before the customer sees the checkout. The local row is written even if the gateway call fails, as a failed transaction, so attempts are auditable `Proposed`: the failed attempt is recorded with status `FAILURE` and the payment row is not created |

### F-PAY-02 — Verify checkout result

| Aspect | Detail |
|---|---|
| Description | Verify the Razorpay checkout signature returned to the browser, then report status |
| Actors | `CUSTOMER` (owner of the payment) |
| Preconditions | Payment exists and belongs to the caller's order |
| Main workflow | Recompute the HMAC over `razorpay_order_id|razorpay_payment_id` with the key secret → compare with `razorpay_signature` → on match, record a `VERIFY_SIGNATURE` transaction and fetch the authoritative payment status from the gateway → update status and publish the outcome event |
| Validation | Signature match using constant-time comparison; the payment must belong to this order |
| Outcome | `200` with `status` (`CAPTURED`, `AUTHORIZED`, `FAILED`, `PENDING`) |
| Failures | Signature mismatch → `400 INVALID_SIGNATURE`, no status change; unknown payment → `404` |
| Business rules | A browser callback never confirms an order by itself. Verification is a convenience for the UI; the webhook remains the authoritative path. Duplicate verification is idempotent |

### F-PAY-03 — Receive a webhook

| Aspect | Detail |
|---|---|
| Description | Accept Razorpay webhooks, verify them, store them and process them asynchronously |
| Actors | Razorpay (public endpoint, no user token) |
| Preconditions | Endpoint reachable; raw body intact |
| Main workflow | Read the raw body → verify `X-Razorpay-Signature` with the webhook secret → insert `payment_webhook_events` with `signature_verified` and `processing_status = RECEIVED` (unique `gateway_event_id`) → return `200` immediately → process in a separate step: `payment.captured` → payment `CAPTURED` + `PAYMENT_SUCCESSFUL`; `payment.failed` → `FAILED` + `PAYMENT_FAILED`; `refund.processed` → refund `PROCESSED` + `REFUND_COMPLETED`; `refund.failed` → `REFUND_FAILED` |
| Validation | Signature verified over the **raw** body, before any deserialisation; event ID present; event type recognised |
| Outcome | `200` to the gateway for accepted events |
| Failures | Invalid signature → `400` and the event is stored with `signature_verified = false` and `processing_status = IGNORED`; duplicate event → `200` with no reprocessing; unknown event type → `200` with `IGNORED` |
| Business rules | The event is stored **before** acknowledgement, so a crash after `200` cannot lose it. Processing is idempotent by `gateway_event_id`. The endpoint must tolerate out-of-order delivery |

### F-PAY-04 — Payment status and projection

| Aspect | Detail |
|---|---|
| Description | Expose a payment's state to its customer and to services |
| Actors | `CUSTOMER` (owner), Order, Commission, `ADMIN` |
| Outcome | `200` with status, amount, gateway IDs and refund summary |
| Business rules | Gateway secrets, signatures and raw payloads are never returned to a customer; raw payloads are admin-only |

### F-PAY-05 — Refund request

| Aspect | Detail |
|---|---|
| Description | Refund all or part of a captured payment, linked to a cancellation or return |
| Actors | Order Service (internal), `ADMIN` (`refund.approve`) |
| Preconditions | Payment `CAPTURED`; refundable balance sufficient; `Idempotency-Key` present |
| Main workflow | Validate against captured minus already-refunded → insert `refunds` `INITIATED` → call Razorpay refund → record transaction → on success mark `PROCESSED` and publish `REFUND_COMPLETED`; on failure mark `FAILED` and publish `REFUND_FAILED` with retry metadata |
| Validation | `amount_paise > 0` and `sum(processed + in-flight refunds) <= captured amount`; one idempotency key per intended refund |
| Outcome | `201` with refund ID and status |
| Failures | Over-refund → `422 REFUND_EXCEEDS_BALANCE`; payment not captured → `409 PAYMENT_NOT_CAPTURED`; gateway error → refund row `FAILED`, retryable |
| Business rules | Refunds are per seller order (from cancellation) or per item (from a return), but always draw on the single parent payment. Partial refunds are allowed while the balance lasts. Refund amount is computed by Order from snapshots; Payment does not recalculate it, only bounds it |

### F-PAY-06 — Refund retry and reconciliation

| Aspect | Detail |
|---|---|
| Description | Retry failed refunds and detect stuck states |
| Actors | System, `ADMIN` |
| Workflow | Scheduled job retries `FAILED` refunds up to 5 attempts with backoff → alerts after exhaustion; reconciliation job checks payments `CAPTURED` where the order is not confirmed and raises a case |
| Business rules | Retries reuse the same refund idempotency key so the gateway cannot double-refund. A manually triggered retry is an admin action with an audit record |

### F-PAY-07 — Admin payment and refund oversight

| Aspect | Detail |
|---|---|
| Description | Search payments and refunds, inspect webhook history, trigger a refund |
| Actors | `ADMIN`, `SUPER_ADMIN`, `SUPPORT` (read) |
| Filters | `status`, gateway payment ID, order ID, date range, amount range |
| Business rules | Raw webhook payloads are visible to `ADMIN` only. Every manual refund is audited with actor and reason |

### F-PAY-08 — COD exclusion

| Aspect | Detail |
|---|---|
| Description | The service accepts only online gateway payments |
| Business rules | No COD payment method constant exists; no COD status exists; any request carrying a payment method other than `RAZORPAY` is rejected with `422 UNSUPPORTED_PAYMENT_METHOD` |

## 3. Internal module structure

```text
src/main/java/com/slicko/payment/
├── PaymentServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, RazorpayProperties, HttpClientConfig, SchedulingConfig, OpenApiConfig)
├── controller/
│   ├── PaymentController.java
│   ├── PaymentVerificationController.java
│   ├── RazorpayWebhookController.java
│   ├── admin/PaymentAdminController.java
│   ├── admin/RefundAdminController.java
│   └── internal/InternalPaymentController.java
├── dto/
│   ├── request/  (CreatePaymentRequest, VerifyPaymentRequest, RefundRequest, DecisionRequest)
│   └── response/ (PaymentResponse, PaymentStatusResponse, RefundResponse, WebhookAckResponse)
├── entity/       (Payment, PaymentTransaction, Refund, PaymentWebhookEvent)
├── enums/        (PaymentStatus, TransactionType, TransactionStatus, RefundStatus, WebhookProcessingStatus, Gateway)
├── exception/    (GlobalExceptionHandler, SignatureVerificationException, RefundLimitException, ErrorCode)
├── mapper/       (PaymentMapper, RefundMapper)
├── repository/   (PaymentRepository, PaymentTransactionRepository, RefundRepository, WebhookEventRepository)
├── service/
│   ├── PaymentCreationService.java
│   ├── PaymentVerificationService.java
│   ├── WebhookIngestionService.java
│   ├── WebhookProcessingService.java
│   ├── RefundService.java
│   ├── RefundRetryJob.java
│   ├── ReconciliationService.java
│   └── PaymentQueryService.java
├── gateway/
│   ├── RazorpayClient.java
│   ├── RazorpaySignatureVerifier.java
│   └── model/ (RazorpayOrder, RazorpayPayment, RazorpayRefund, RazorpayWebhookEvent)
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/PaymentEventPublisher.java
│   └── consumer/OrderLifecycleListener.java
└── util/         (HmacUtils, MoneyMath, PayloadRedactor)
```

## 4. Database design

Database: `payment_db`. Four domain tables plus standard `outbox_events` and `processed_events`.

> **Implementation note:** the deployed schema is the Flyway `V1` baseline plus `V2__payment_service_business_fields.sql`. It retains the UUID column names `rzp_order_id`, `rzp_payment_id`, and `amount`; `V2` adds payment ownership, request hashes, expiry/capture/failure metadata, refund retry metadata, and the active-payment index. The tables below describe the logical model and are not literal SQL column names.

### 4.1 `payments`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public payment ID |
| order_id | UUID | — | — | No | — | indexed, no FK | Parent order |
| customer_auth_user_id | UUID | — | — | No | — | indexed | Buyer |
| gateway | VARCHAR(20) | — | — | No | `'RAZORPAY'` | `CHECK (gateway IN ('RAZORPAY'))` | Only gateway in the MVP |
| gateway_order_id | VARCHAR(64) | — | — | No | — | `UNIQUE` | Razorpay order ID |
| gateway_payment_id | VARCHAR(64) | — | — | Yes | NULL | `UNIQUE` | Razorpay payment ID once known |
| amount_paise | BIGINT | — | — | No | — | `CHECK (amount_paise > 0)` | Amount to collect |
| currency | CHAR(3) | — | — | No | `'INR'` | `CHECK (currency = 'INR')` | Currency |
| status | VARCHAR(12) | — | — | No | `'CREATED'` | `CHECK (status IN ('CREATED','AUTHORIZED','CAPTURED','FAILED','EXPIRED'))` | Payment state |
| method | VARCHAR(32) | — | — | Yes | NULL | — | Gateway-reported method (`card`, `upi`, …) |
| captured_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Capture time |
| failed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Failure time |
| failure_code | VARCHAR(64) | — | — | Yes | NULL | — | Gateway code |
| failure_reason | VARCHAR(255) | — | — | Yes | NULL | — | Gateway description |
| idempotency_key | VARCHAR(128) | — | — | No | — | `UNIQUE` | Creation idempotency |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_payments_public_id`, `uq_payments_gateway_order`, `uq_payments_gateway_payment`, `uq_payments_idempotency`, `ix_payments_order (order_id)`, `ix_payments_status_created (status, created_at DESC)`.

Partial unique `Proposed` for one active payment per order:

```sql
CREATE UNIQUE INDEX uq_payments_one_active_per_order
  ON payments (order_id) WHERE status IN ('CREATED','AUTHORIZED','CAPTURED');
```

### 4.2 `payment_transactions`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| payment_id | BIGINT | — | `payments.id` | No | — | `ON DELETE CASCADE` | Payment |
| transaction_type | VARCHAR(24) | — | — | No | — | `CHECK (transaction_type IN ('CREATE_ORDER','AUTHORIZE','CAPTURE','VERIFY_SIGNATURE','WEBHOOK_STATUS','REFUND'))` | Kind |
| gateway_transaction_id | VARCHAR(64) | — | — | Yes | NULL | — | Gateway identifier |
| status | VARCHAR(12) | — | — | No | — | `CHECK (status IN ('PENDING','SUCCESS','FAILURE'))` | Result |
| request_payload | JSONB | — | — | Yes | NULL | — | Redacted request summary |
| response_payload | JSONB | — | — | Yes | NULL | — | Redacted response summary |
| error_code | VARCHAR(64) | — | — | Yes | NULL | — | Failure code |
| error_description | VARCHAR(255) | — | — | Yes | NULL | — | Failure text |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | When |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Row creation |

Index: `ix_payment_transactions_payment (payment_id, occurred_at)`.

Redaction rule: payloads never contain card numbers, CVV, UPI handles in full, or the key secret. Only IDs, amounts, statuses and error codes are stored.

### 4.3 `refunds`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public refund ID |
| payment_id | BIGINT | — | `payments.id` | No | — | `ON DELETE RESTRICT` | Source payment |
| order_id | UUID | — | — | No | — | indexed | Order |
| seller_order_id | UUID | — | — | Yes | NULL | — | Portion being refunded |
| cancellation_request_id | UUID | — | — | Yes | NULL | — | Cause |
| return_request_id | UUID | — | — | Yes | NULL | — | Cause |
| amount_paise | BIGINT | — | — | No | — | `CHECK (amount_paise > 0)` | Refund amount |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| reason_code | VARCHAR(40) | — | — | No | — | — | e.g. `ORDER_CANCELLED`, `RETURN_APPROVED`, `LATE_PAYMENT`, `ADMIN_ADJUSTMENT` |
| reason | VARCHAR(255) | — | — | Yes | NULL | — | Note |
| status | VARCHAR(12) | — | — | No | `'INITIATED'` | `CHECK (status IN ('INITIATED','PROCESSED','FAILED'))` | State |
| gateway_refund_id | VARCHAR(64) | — | — | Yes | NULL | `UNIQUE` | Razorpay refund ID |
| idempotency_key | VARCHAR(128) | — | — | No | — | `UNIQUE` | Retry safety |
| initiated_by | UUID | — | — | Yes | NULL | — | Admin or NULL for system |
| initiated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Start |
| processed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Success time |
| failed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Failure time |
| failure_reason | VARCHAR(255) | — | — | Yes | NULL | — | Reason |
| attempt_count | INT | — | — | No | `0` | `CHECK (attempt_count >= 0)` | Retries |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `ix_refunds_payment (payment_id)`, `ix_refunds_order (order_id)`, `ix_refunds_status (status, initiated_at)`, `uq_refunds_idempotency`.

Over-refund guard, enforced in the service inside the transaction that inserts the refund:

```sql
SELECT amount_paise FROM payments WHERE id = :paymentId FOR UPDATE;
SELECT COALESCE(SUM(amount_paise),0) FROM refunds
 WHERE payment_id = :paymentId AND status IN ('INITIATED','PROCESSED');
-- reject when already_refunded + requested > payment.amount_paise
```

### 4.4 `payment_webhook_events`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| gateway_event_id | VARCHAR(96) | — | — | No | — | `UNIQUE` | Gateway event identity |
| event_type | VARCHAR(64) | — | — | No | — | — | e.g. `payment.captured` |
| payment_id | BIGINT | — | `payments.id` | Yes | NULL | `ON DELETE SET NULL` | Related local payment when resolvable |
| gateway_order_id | VARCHAR(64) | — | — | Yes | NULL | — | Gateway order |
| gateway_payment_id | VARCHAR(64) | — | — | Yes | NULL | — | Gateway payment |
| signature_verified | BOOLEAN | — | — | No | `false` | — | Signature outcome |
| raw_payload | JSONB | — | — | No | — | — | Full body for reconciliation |
| headers | JSONB | — | — | Yes | NULL | — | Signature header and content type |
| processing_status | VARCHAR(12) | — | — | No | `'RECEIVED'` | `CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED','FAILED'))` | State |
| processed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Processing time |
| failure_reason | VARCHAR(255) | — | — | Yes | NULL | — | Why processing failed |
| received_at | TIMESTAMPTZ | — | — | No | `now()` | — | Arrival |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Row creation |

Indexes: `uq_webhook_events_gateway_event`, `ix_webhook_events_status (processing_status, received_at)`, `ix_webhook_events_payment (payment_id)`.

### 4.5 Business validations

1. One active payment per order.
2. Refunded total never exceeds the captured amount.
3. Refund and payment idempotency keys are unique.
4. A webhook event ID is processed once.
5. A payment can only move forward through its state model.
6. No secret, card data or raw signature is stored in a transaction payload.

## 5. Entity relationship diagram

```mermaid
erDiagram
    PAYMENTS ||--o{ PAYMENT_TRANSACTIONS : "records"
    PAYMENTS ||--o{ REFUNDS : "refunds"
    PAYMENTS ||--o{ PAYMENT_WEBHOOK_EVENTS : "observed in"

    PAYMENTS {
        bigint id PK
        uuid public_id UK
        uuid order_id
        varchar gateway_order_id UK
        varchar gateway_payment_id UK
        bigint amount_paise
        varchar status
        varchar idempotency_key UK
    }
    PAYMENT_TRANSACTIONS {
        bigint id PK
        uuid public_id UK
        bigint payment_id FK
        varchar transaction_type
        varchar status
    }
    REFUNDS {
        bigint id PK
        uuid public_id UK
        bigint payment_id FK
        uuid seller_order_id
        bigint amount_paise
        varchar status
        varchar idempotency_key UK
    }
    PAYMENT_WEBHOOK_EVENTS {
        bigint id PK
        varchar gateway_event_id UK
        varchar event_type
        boolean signature_verified
        varchar processing_status
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **10** (2 customer, 1 webhook, 3 admin, 4 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/payments/{paymentId}` | Payment status for the buyer | Yes | Owner, `ADMIN` |
| 2 | POST | `/payments/{paymentId}/verify` | Verify checkout signature | Yes | Owner |
| 3 | POST | `/webhooks/razorpay` | Razorpay webhook | No | Signature verified |
| 4 | GET | `/admin/payments` | Payment search | Yes | `order.read.all` |
| 5 | GET | `/admin/refunds` | Refund search | Yes | `refund.approve` |
| 6 | POST | `/admin/payments/{paymentId}/refunds` | Manual refund | Yes | `refund.approve` |
| 7 | POST | `/internal/v1/payments` | Create payment for order | Yes | Order Service |
| 8 | GET | `/internal/v1/payments/{paymentId}` | Payment projection | Yes | Order, Commission |
| 9 | GET | `/internal/v1/payments/by-order/{orderId}` | Payment for an order | Yes | Order, Commission |
| 10 | POST | `/internal/v1/payments/{paymentId}/refunds` | Refund from cancellation/return | Yes | Order Service |

### 6.2 Create payment

`POST /internal/v1/payments`
Headers: `Idempotency-Key: pay-3c9a8b7d-1`, `X-Caller-Service: order-service`, `X-Internal-Service-Token: <shared-secret>`, `Authorization: Bearer <customer-jwt>`

```json
{
  "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "amountPaise": 764700,
  "currency": "INR",
  "customerAuthUserId": "f1e2d3c4-b5a6-4789-8c0d-1e2f3a4b5c6d"
}
```

`201 Created`

Before creating a gateway order, Payment fetches Order's payment context and checks that the amount, currency, payable state, and customer match the authenticated caller.

```json
{
  "data": {
    "paymentId": "e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "gateway": "RAZORPAY",
    "gatewayOrderId": "order_Nq1xYzABC123",
    "amountPaise": 764700,
    "currency": "INR",
    "status": "CREATED",
    "checkoutKey": "rzp_test_1DP5mmOlF5G5ag",
    "expiresAt": "2026-12-08T10:15:00Z"
  }
}
```

Errors: `409 ORDER_NOT_PAYABLE`, `422 AMOUNT_MISMATCH`, `503 GATEWAY_UNAVAILABLE`.

### 6.3 Verify checkout

`POST /api/v1/payments/{paymentId}/verify`

```json
{
  "razorpayOrderId": "order_Nq1xYzABC123",
  "razorpayPaymentId": "pay_Nq1xYzDEF456",
  "razorpaySignature": "9a1b2c3d4e5f..."
}
```

`200 OK`

```json
{ "data": { "paymentId": "e2d1c0b9-...", "status": "CAPTURED", "capturedAt": "2026-12-08T10:01:10Z" } }
```

`400 INVALID_SIGNATURE` if the HMAC does not match; the status is unchanged and nothing is published.

### 6.4 Webhook

`POST /api/v1/webhooks/razorpay`
Headers: `X-Razorpay-Signature: <hmac>`, `Content-Type: application/json`

```json
{
  "entity": "event",
  "account_id": "acc_ABC123",
  "event": "payment.captured",
  "contains": ["payment"],
  "payload": {
    "payment": {
      "entity": {
        "id": "pay_Nq1xYzDEF456",
        "order_id": "order_Nq1xYzABC123",
        "amount": 764700,
        "currency": "INR",
        "status": "captured",
        "method": "upi",
        "captured_at": 1765188070
      }
    }
  },
  "created_at": 1765188070
}
```

`200 OK`

```json
{ "status": "accepted" }
```

Behaviour:

| Condition | Response | Storage |
|---|---|---|
| Valid signature, new event | `200` | `signature_verified=true`, `RECEIVED` then processed |
| Valid signature, duplicate event | `200` | Nothing new; existing row untouched |
| Invalid signature | `400` | `signature_verified=false`, `IGNORED`, alert |
| Unknown event type | `200` | `IGNORED` |
| Malformed JSON after signature check | `400` | `FAILED` with reason |

### 6.5 Refund

`POST /internal/v1/payments/{paymentId}/refunds`
Headers: `Idempotency-Key: refund-SO-2026-000123-B`

```json
{
  "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "sellerOrderId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
  "amountPaise": 514800,
  "reasonCode": "ORDER_CANCELLED",
  "reason": "Customer cancelled before dispatch"
}
```

`201 Created`

```json
{
  "data": {
    "refundId": "11aa22bb-33cc-4dd4-9ee5-ff6677889900",
    "paymentId": "e2d1c0b9-...",
    "amountPaise": 514800,
    "status": "PROCESSED",
    "gatewayRefundId": "rfnd_Nq1xYzGHI789",
    "processedAt": "2026-12-08T12:30:05Z"
  }
}
```

Errors: `422 REFUND_EXCEEDS_BALANCE`, `409 PAYMENT_NOT_CAPTURED`, `409 IDEMPOTENCY_KEY_REUSED`, `503 GATEWAY_UNAVAILABLE` (refund row `FAILED`, retryable).

### 6.6 Validation rules

| Field | Rule |
|---|---|
| `amountPaise` | > 0; equals order total on creation; ≤ remaining refundable balance on refund |
| `currency` | `INR` |
| `paymentMethod` | Only `RAZORPAY`; anything else → `422 UNSUPPORTED_PAYMENT_METHOD` |
| Signatures | Constant-time HMAC comparison over raw bytes |
| Pagination | `page ≥ 0`, `size ≤ 100` |

## 7. Kafka events

### 7.1 Produced

Topic `slicko.payment.payment.v1`, key = order `public_id`.

| Event | Trigger | Payload | Consumers |
|---|---|---|---|
| `PAYMENT_INITIATED` | Payment created | `paymentId, orderId, amountPaise, gatewayOrderId, expiresAt` | Order (audit), Notification |
| `PAYMENT_SUCCESSFUL` | Verified capture (webhook or verification) | `paymentId, orderId, amountPaise, currency, gatewayPaymentId, capturedAt, method` | Order, Commission, Notification |
| `PAYMENT_FAILED` | Gateway failure | `paymentId, orderId, failureCode, failureReason, failedAt` | Order, Notification |
| `PAYMENT_EXPIRED` | Gateway expiry or abandonment | `paymentId, orderId, expiredAt` | Order |
| `REFUND_INITIATED` | Refund row created | `refundId, paymentId, orderId, sellerOrderId, amountPaise` | Order, Notification |
| `REFUND_COMPLETED` | Gateway confirms refund | `refundId, paymentId, orderId, sellerOrderId, amountPaise, processedAt` | Order, Commission, Notification |
| `REFUND_FAILED` | Refund attempt failed | `refundId, paymentId, orderId, amountPaise, failureReason, attempts` | Order, Notification |

Event example:

```json
{
  "eventId": "7f6e5d4c-3b2a-4c1d-9e8f-0a1b2c3d4e5f",
  "eventType": "PAYMENT_SUCCESSFUL",
  "aggregateId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "occurredAt": "2026-12-08T10:01:12Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "paymentId": "e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "amountPaise": 764700,
    "currency": "INR",
    "gatewayPaymentId": "pay_Nq1xYzDEF456",
    "capturedAt": "2026-12-08T10:01:10Z",
    "method": "upi"
  }
}
```

### 7.2 Consumed

Topic `slicko.order.order.v1`, group `payment-service`.

| Event | Effect |
|---|---|
| `ORDER_CANCELLED` | Mark any `CREATED` payment for the order as `EXPIRED`; no charge should follow |
| `ORDER_REFUND_PENDING` | Safety net: if a refund was requested but no refund row exists, record an operational case (Order normally calls the refund endpoint synchronously) |

Idempotency: `processed_events`; the payment state machine is transition-guarded.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Order | `GET /internal/v1/orders/{orderId}/payment-context` | Verify amount before creating a gateway order | Reject creation |
| Outbound | Razorpay | HTTPS API | Order, refund, status | `503`, recorded failed transaction |
| Inbound | Order | Create payment, create refund | Checkout and cancellation | Return error; Order compensates |
| Inbound | Razorpay | Webhook | Authoritative payment outcomes | Persist then process; `200` even if processing is deferred |
| Outbound | Order, Commission, Notification | Events | Outcomes | Retry then DLT |

## 9. Security

| Concern | Rule |
|---|---|
| Secrets | Razorpay key secret, webhook secret, and the Order-to-Payment internal token are configuration only; never logged or stored in a table |
| Webhook authenticity | HMAC over the raw body; constant-time compare; signature failures are stored as ignored and return `400` |
| Replay | Unique `gateway_event_id`; duplicate events cannot change state twice |
| Browser trust | A client callback alone never marks a payment successful |
| Refund authorisation | Internal callers or `refund.approve`; amounts bounded by the captured balance |
| Data minimisation | No card data, CVV or full payment instrument details stored |
| Ownership | A customer can read only their own payment |
| Audit | Payment gateway interactions, verified webhook deliveries, refunds, and event publications have durable database records |
| Internal routes | Require a valid JWT, shared internal token, and allowed caller-service header |

## 10. Business workflows and state transitions

### 10.1 Payment state model

```mermaid
stateDiagram-v2
    [*] --> CREATED: gateway order created
    CREATED --> AUTHORIZED: gateway authorises (optional)
    CREATED --> CAPTURED: webhook/verification capture
    CREATED --> FAILED: gateway failure
    CREATED --> EXPIRED: abandoned or order cancelled
    AUTHORIZED --> CAPTURED: capture confirmed
    AUTHORIZED --> FAILED: capture fails
    CAPTURED --> [*]
    FAILED --> [*]
    EXPIRED --> [*]
```

### 10.2 Capture via webhook

```mermaid
sequenceDiagram
    autonumber
    participant R as Razorpay
    participant P as Payment
    participant D as payment_db
    participant K as Kafka
    participant O as Order
    R->>P: POST /webhooks/razorpay (raw body + signature)
    P->>P: verify HMAC over raw bytes
    P->>D: insert webhook event (unique gateway_event_id)
    P-->>R: 200 accepted
    P->>D: locate payment by gateway_order_id
    P->>D: payment CAPTURED + transaction + outbox PAYMENT_SUCCESSFUL
    P->>K: publish
    K->>O: PAYMENT_SUCCESSFUL
    O->>O: confirm order and commit stock
```

### 10.3 Refund

```mermaid
flowchart TD
    A["Refund request"] --> B["Lock payment row"]
    B --> C{"captured?"}
    C -- No --> D["409 PAYMENT_NOT_CAPTURED"]
    C -- Yes --> E{"already_refunded + amount <= captured?"}
    E -- No --> F["422 REFUND_EXCEEDS_BALANCE"]
    E -- Yes --> G["Insert refund INITIATED + idempotency key"]
    G --> H["Call gateway refund"]
    H --> I{"success?"}
    I -- Yes --> J["PROCESSED + REFUND_COMPLETED"]
    I -- No --> K["FAILED + REFUND_FAILED"]
    K --> L["Retry job: same idempotency key, max 5"]
```

### 10.4 Failure and recovery

| Scenario | Handling |
|---|---|
| Gateway timeout on create | No local payment row; Order sees `503` and compensates |
| Gateway timeout on refund | Refund row becomes retryable; retries use the same idempotency key, up to five attempts |
| Webhook arrives twice | Second delivery hits the unique gateway event ID and is acknowledged without effect |
| Webhook arrives before its payment/refund row | Event remains `RECEIVED` and is retried by the webhook processor |
| Payment captured after order cancelled | Payment stays `CAPTURED`; Order initiates a refund with reason `LATE_PAYMENT` |
| Key rotated | Old secret retained for a transition window in configuration `Proposed` |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | HMAC verification (valid, invalid, tampered body); amount arithmetic; refund balance; state transition table; payload redaction |
| Service | Create → capture → confirm; create failure; refund full and partial; over-refund rejected; duplicate webhook; late capture |
| Controller | All 10 endpoints; signature failure; ownership; admin permissions; webhook response codes |
| Repository | Unique gateway IDs; unique idempotency keys; one active payment per order; refund sum guard under concurrency |
| Integration | Flyway from empty; outbox with state change; Razorpay client stubbed with realistic responses |
| Security | Forged webhook rejected; replayed event ignored; signature computed over modified body fails; secrets absent from logs |
| Negative | Refund without capture; refund more than remaining; verify with the wrong order's payment; unsupported payment method |
| Reconciliation | A scheduled job creates durable cases for captures without an `ORDER_CONFIRMED` event; refund retries and stale payment expiry are also scheduled |
