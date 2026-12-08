# Commission Management Service

**Service:** `commission-service` · **Database:** `commission_db` · **Port (local):** 8089

**Purpose:** compute what the platform earns and what each seller is owed, keep a ledger that survives refunds and cancellations, and manage settlement batches that admins pay outside the system.

**Related:** [order-service](order-service.md) · [payment-service](payment-service.md) · [seller portal](../05-FRONTEND/seller-portal.md) · [admin portal](../05-FRONTEND/admin-portal.md)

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

Make the marketplace's economics auditable: for every confirmed seller order, record the rule that applied, the commission taken and the amount owed to the seller, then adjust it correctly when money goes back to the customer.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Commission rules | Global, category and seller rules with rates, bases, caps and effective dates |
| Calculation | Apply the winning rule per seller order and store a rule snapshot |
| Seller earnings ledger | Append-only entries for sale, commission, reversals and adjustments |
| Refund and cancellation adjustment | Reverse or reduce earnings when money is returned |
| Settlements | Create, review, approve, mark paid or cancel a settlement batch |
| Seller views | Earnings summary, ledger and settlement history for one seller |
| Admin views | Platform commission totals, rule administration, settlement management |

### 1.3 Scope

Included: rules, calculation, ledger, adjustments, settlement records and status, seller and admin reporting APIs.

Excluded: payment capture (Payment), actual transfer of money to sellers (`Not in MVP Scope` — external manual payout), tax reporting and invoices (`Not in MVP Scope`; PD-04), seller payout account verification (`Not in MVP Scope`), pricing and discounts (Catalog, Order).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Order | Seller-order confirmation, cancellation, completion and refund events |
| Depends on | Payment | Refund completion events |
| Depends on | Seller | Seller identity and status for rule scope and reporting |
| Depended on by | Notification | Seller earnings and settlement emails |
| Depended on by | Admin portal | Rule and settlement management |

## 2. Functional requirements

### F-COM-01 — Manage commission rules

| Aspect | Detail |
|---|---|
| Description | Admins create and maintain commission rules |
| Actors | `ADMIN`, `SUPER_ADMIN` with `commission.manage` |
| Preconditions | Rate and base chosen; effective dates valid |
| Main workflow | Validate → close any overlapping active rule of the same scope → insert new rule → audit |
| Validation | `rate_bps` 0–5000 `Proposed`; `calculation_base` from the enum; scope consistency (category scope requires `category_id`, seller scope requires `seller_id`, global requires neither); `effective_from` < `effective_to` when both set; no overlapping active rule for the same scope and target |
| Outcome | `201`/`200` |
| Failures | Overlap → `409 RULE_OVERLAP`; invalid scope → `422 INVALID_RULE_SCOPE`; rate out of range → `400 VALIDATION_ERROR` |
| Business rules | Rules are never edited retroactively in a way that changes past calculations: existing `seller_commissions` rows keep their snapshot. Precedence when several rules match: seller-specific beats category, category beats global, then the latest `effective_from` wins `Proposed` |

### F-COM-02 — Calculate commission on confirmation

| Aspect | Detail |
|---|---|
| Description | On seller-order confirmation, determine the applicable rule, compute commission and post the ledger |
| Actors | System (`SELLER_ORDER_CONFIRMED`) |
| Preconditions | Seller order confirmed; no existing commission for that seller order |
| Main workflow | Deduplicate → resolve rule by precedence and date → compute base → compute commission → insert `seller_commissions` with `rule_snapshot` → insert `seller_earnings` entries (`SALE`, `COMMISSION`) → commit → outbox `COMMISSION_CALCULATED` |
| Validation | Gross amount > 0; currency matches; rate within bounds; commission ≤ gross |
| Outcome | Ledger entries created, status `PENDING` until delivery eligibility |
| Failures | No rule found → use the platform default rule if configured, otherwise `422 NO_APPLICABLE_RULE` and alert; duplicate event → skipped |
| Business rules | Calculation is idempotent per seller order via a unique constraint. The gross amount is the seller-order subtotal minus its discount, excluding shipping and tax unless the base says otherwise. Rounding is `HALF_UP` to the paise `Proposed` |

### F-COM-03 — Mark earnings eligible

| Aspect | Detail |
|---|---|
| Description | Earnings become payable after delivery and any hold period |
| Actors | System (`ORDER_DELIVERED` via seller-order status) |
| Preconditions | Seller order delivered; no open return for the whole seller order |
| Workflow | Set `seller_earnings.status = ELIGIBLE`, `eligible_at` |
| Business rules | The hold period after delivery is `Pending Decision` PD-09; the default in examples is zero (eligible on delivery) |

### F-COM-04 — Refund and cancellation adjustment

| Aspect | Detail |
|---|---|
| Description | Reverse or reduce commission when an order is cancelled or a return is refunded |
| Actors | System (`REFUND_COMPLETED`, `ORDER_CANCELLED`) |
| Preconditions | A commission exists for the seller order |
| Workflow | Compute the reversed portion proportional to the refunded amount → insert `commission_adjustments` → post a `REFUND_REVERSAL` or `CANCELLATION_REVERSAL` ledger entry with a negative net → mark the original commission `ADJUSTED` or `REVERSED` when fully reversed |
| Validation | Reversal never exceeds the original gross; duplicate refund events are ignored by idempotency key |
| Outcome | Seller payable reduced by the commission portion of the refunded amount |
| Failures | Refund event for an unknown seller order → stored and alerted, not silently dropped |
| Business rules | The customer refund is the full amount paid, including any tax; the commission reversal applies only to the platform's commission portion. Whether the seller absorbs gateway fees is PD-10 |

### F-COM-05 — Seller earnings view

| Aspect | Detail |
|---|---|
| Description | A seller sees totals and the ledger |
| Actors | `SELLER` (own) |
| Fields | `pendingPaise`, `eligiblePaise`, `settledPaise`, `adjustedPaise`, `lifetimeGrossPaise`, `lifetimeCommissionPaise` |
| Filters | date range, entry type, settlement |
| Business rules | Only the seller's own entries. No other seller's data is reachable by ID |

### F-COM-06 — Create settlement batch

| Aspect | Detail |
|---|---|
| Description | Admin creates a settlement for a seller covering a period of eligible, unsettled earnings |
| Actors | `ADMIN` with `settlement.manage` |
| Preconditions | Seller has eligible, unsettled ledger entries |
| Workflow | Select entries in the period → compute totals → insert `settlements` (`DRAFT`) and `settlement_items` → link entries |
| Validation | Period valid; no entry settled twice; net payable > 0 |
| Outcome | `201` with settlement and item count |
| Failures | No eligible entries → `422 NOTHING_TO_SETTLE`; entry already in another open settlement → `409 EARNING_ALREADY_ALLOCATED` |
| Business rules | A ledger entry belongs to at most one settlement. Settlement is manual; no payout API exists |

### F-COM-07 — Settlement workflow

| Aspect | Detail |
|---|---|
| Description | Move a settlement through review, approval, payment and failure |
| Actors | `ADMIN`, `SUPER_ADMIN` |
| Transitions | `DRAFT → PENDING_REVIEW → APPROVED → PAID`, plus `FAILED` and `CANCELLED` |
| Validation | Approval requires a different admin from the creator `Proposed`; marking paid requires a payment reference (UTR/bank reference) and a paid date |
| Outcome | `200` with new status; earnings become `SETTLED` on payment |
| Failures | Invalid transition → `409 INVALID_STATE_TRANSITION`; missing reference → `400 VALIDATION_ERROR` |
| Business rules | Cancelling a settlement releases its items back to unsettled. Marking paid is irreversible without a new adjustment |

### F-COM-08 — Admin commission oversight

| Aspect | Detail |
|---|---|
| Description | View commission totals, per-order commission detail and adjustments |
| Actors | `ADMIN`, `SUPPORT` (read) |
| Filters | seller, date range, status |
| Business rules | `SUPPORT` has no access to settlement actions |

## 3. Internal module structure

```text
src/main/java/com/slicko/commission/
├── CommissionServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, SchedulingConfig, OpenApiConfig)
├── controller/
│   ├── SellerEarningsController.java
│   ├── SellerSettlementController.java
│   ├── admin/CommissionRuleController.java
│   ├── admin/CommissionAdminController.java
│   ├── admin/SettlementAdminController.java
│   └── internal/InternalCommissionController.java
├── dto/
│   ├── request/  (RuleRequest, AdjustmentRequest, SettlementCreateRequest, SettlementDecisionRequest, MarkPaidRequest)
│   └── response/ (RuleResponse, CommissionResponse, EarningsSummaryResponse, LedgerEntryResponse, SettlementResponse)
├── entity/       (CommissionRule, SellerCommission, SellerEarning, Settlement, SettlementItem, CommissionAdjustment)
├── enums/        (RuleScope, CalculationBase, CommissionStatus, EarningEntryType, EarningStatus, SettlementStatus, AdjustmentType)
├── exception/    (GlobalExceptionHandler, RuleResolutionException, ErrorCode)
├── mapper/       (RuleMapper, CommissionMapper, SettlementMapper)
├── repository/   (CommissionRuleRepository, SellerCommissionRepository, SellerEarningRepository, SettlementRepository, SettlementItemRepository, AdjustmentRepository)
├── service/
│   ├── RuleResolutionService.java
│   ├── CommissionCalculator.java
│   ├── CommissionPostingService.java
│   ├── AdjustmentService.java
│   ├── EarningsEligibilityService.java
│   ├── SettlementService.java
│   ├── EarningsQueryService.java
│   └── MoneyMath.java
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/CommissionEventPublisher.java
│   └── consumer/ (OrderLifecycleListener.java, PaymentRefundListener.java)
└── util/         (BasisPoints, PeriodCalculator)
```

## 4. Database design

Database: `commission_db`. Six domain tables plus standard technical tables.

### 4.1 `commission_rules`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| scope | VARCHAR(12) | — | — | No | — | `CHECK (scope IN ('GLOBAL','CATEGORY','SELLER'))` | Applicability |
| category_id | UUID | — | — | Yes | NULL | — | Required for `CATEGORY` |
| seller_id | UUID | — | — | Yes | NULL | — | Required for `SELLER` |
| rate_bps | INT | — | — | No | — | `CHECK (rate_bps BETWEEN 0 AND 5000)` | 1250 = 12.50% |
| calculation_base | VARCHAR(32) | — | — | No | `'ITEM_SUBTOTAL_AFTER_DISCOUNT'` | `CHECK (calculation_base IN ('ITEM_SUBTOTAL','ITEM_SUBTOTAL_AFTER_DISCOUNT','ITEM_TOTAL_WITH_TAX'))` | Base (PD-08) |
| min_fee_paise | BIGINT | — | — | Yes | NULL | `CHECK (min_fee_paise IS NULL OR min_fee_paise >= 0)` | Floor |
| max_fee_paise | BIGINT | — | — | Yes | NULL | `CHECK (max_fee_paise IS NULL OR max_fee_paise >= COALESCE(min_fee_paise,0))` | Cap |
| effective_from | TIMESTAMPTZ | — | — | No | `now()` | — | Start |
| effective_to | TIMESTAMPTZ | — | — | Yes | NULL | `CHECK (effective_to IS NULL OR effective_to > effective_from)` | End, NULL = open |
| status | VARCHAR(10) | — | — | No | `'ACTIVE'` | `CHECK (status IN ('ACTIVE','INACTIVE'))` | Rule state |
| created_by | UUID | — | — | Yes | NULL | — | Admin |
| notes | VARCHAR(500) | — | — | Yes | NULL | — | Rationale |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Scope constraint:

```sql
CHECK (
  (scope = 'GLOBAL'   AND category_id IS NULL AND seller_id IS NULL) OR
  (scope = 'CATEGORY' AND category_id IS NOT NULL AND seller_id IS NULL) OR
  (scope = 'SELLER'   AND seller_id IS NOT NULL AND category_id IS NULL)
)
```

Indexes: `ix_commission_rules_scope (scope, status, effective_from DESC)`, partial unique to prevent two open rules for the same target:

```sql
CREATE UNIQUE INDEX uq_commission_rules_open_target
  ON commission_rules (scope, COALESCE(category_id,'00000000-0000-0000-0000-000000000000'::uuid),
                       COALESCE(seller_id,'00000000-0000-0000-0000-000000000000'::uuid))
  WHERE status = 'ACTIVE' AND effective_to IS NULL;
```

### 4.2 `seller_commissions`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| seller_order_id | UUID | — | — | No | — | `UNIQUE` | Idempotency anchor |
| order_id | UUID | — | — | No | — | indexed | Parent order |
| seller_id | UUID | — | — | No | — | indexed | Seller |
| rule_id | BIGINT | — | `commission_rules.id` | Yes | NULL | `ON DELETE SET NULL` | Rule used |
| rule_snapshot | JSONB | — | — | No | — | — | Frozen rule at calculation |
| gross_amount_paise | BIGINT | — | — | No | — | `CHECK (gross_amount_paise > 0)` | Base amount |
| commission_rate_bps | INT | — | — | No | — | `CHECK (commission_rate_bps BETWEEN 0 AND 5000)` | Applied rate |
| commission_amount_paise | BIGINT | — | — | No | — | `CHECK (commission_amount_paise >= 0 AND commission_amount_paise <= gross_amount_paise)` | Platform fee |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| status | VARCHAR(12) | — | — | No | `'CALCULATED'` | `CHECK (status IN ('CALCULATED','ADJUSTED','REVERSED'))` | State |
| calculated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Calculation |
| reversed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Full reversal |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

### 4.3 `seller_earnings`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| seller_id | UUID | — | — | No | — | indexed | Seller |
| seller_order_id | UUID | — | — | No | — | indexed | Seller order |
| order_id | UUID | — | — | No | — | indexed | Order |
| entry_type | VARCHAR(24) | — | — | No | — | `CHECK (entry_type IN ('SALE','COMMISSION','REFUND_REVERSAL','CANCELLATION_REVERSAL','ADJUSTMENT','SETTLEMENT'))` | Ledger kind |
| gross_amount_paise | BIGINT | — | — | No | `0` | `CHECK (gross_amount_paise >= 0)` | Gross for this entry |
| commission_amount_paise | BIGINT | — | — | No | `0` | — | Commission component |
| adjustment_amount_paise | BIGINT | — | — | No | `0` | — | Signed adjustment |
| net_amount_paise | BIGINT | — | — | No | — | — | Payable for this entry (can be negative) |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| status | VARCHAR(10) | — | — | No | `'PENDING'` | `CHECK (status IN ('PENDING','ELIGIBLE','SETTLED','REVERSED'))` | Payability |
| eligible_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Delivery hold passed |
| settled_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Included in a paid settlement |
| settlement_id | UUID | — | — | Yes | NULL | — | Settlement reference |
| reference_type | VARCHAR(24) | — | — | Yes | NULL | — | `COMMISSION`, `REFUND`, `CANCELLATION`, `MANUAL` |
| reference_id | UUID | — | — | Yes | NULL | — | Related entity |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

Unique: `uq_seller_earnings_entry UNIQUE (seller_order_id, entry_type, COALESCE(reference_id,'00000000-0000-0000-0000-000000000000'::uuid))`.

Indexes: `ix_seller_earnings_seller_status (seller_id, status, created_at DESC)`, `ix_seller_earnings_settlement (settlement_id)`.

Ledger semantics:

| Entry | `gross` | `commission` | `net` | Purpose |
|---|---|---|---|---|
| `SALE` | seller-order gross | 0 | gross | Records what the seller earned |
| `COMMISSION` | 0 | commission | −commission | Records the platform fee |
| `REFUND_REVERSAL` | 0 | 0 | −(reversed gross − reversed commission) | Reduces payable after a refund |
| `CANCELLATION_REVERSAL` | 0 | 0 | −payable portion | Reduces payable after a cancellation |
| `ADJUSTMENT` | 0 | 0 | signed amount | Manual correction with a reason |

### 4.4 `settlements`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| settlement_number | VARCHAR(24) | — | — | No | — | `UNIQUE` | e.g. `STL-2026-000007` |
| seller_id | UUID | — | — | No | — | indexed | Payee |
| period_start | DATE | — | — | No | — | — | Covered period |
| period_end | DATE | — | — | No | — | `CHECK (period_end >= period_start)` | Covered period |
| gross_amount_paise | BIGINT | — | — | No | — | `CHECK (gross_amount_paise >= 0)` | Sum of gross |
| commission_amount_paise | BIGINT | — | — | No | — | `CHECK (commission_amount_paise >= 0)` | Sum of commission |
| adjustment_amount_paise | BIGINT | — | — | No | `0` | — | Signed adjustments |
| net_payable_paise | BIGINT | — | — | No | — | `CHECK (net_payable_paise = gross_amount_paise - commission_amount_paise + adjustment_amount_paise)` | Amount to pay |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| status | VARCHAR(16) | — | — | No | `'DRAFT'` | `CHECK (status IN ('DRAFT','PENDING_REVIEW','APPROVED','PAID','FAILED','CANCELLED'))` | State |
| created_by | UUID | — | — | Yes | NULL | — | Admin |
| reviewed_by | UUID | — | — | Yes | NULL | — | Admin |
| approved_by | UUID | — | — | Yes | NULL | — | Admin |
| paid_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Manual payment time |
| payment_reference | VARCHAR(64) | — | — | Yes | NULL | — | UTR / bank reference |
| failure_reason | VARCHAR(255) | — | — | Yes | NULL | — | Failure note |
| notes | VARCHAR(500) | — | — | Yes | NULL | — | Internal note |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Constraint for paid settlements:

```sql
CHECK (status <> 'PAID' OR (paid_at IS NOT NULL AND payment_reference IS NOT NULL))
```

### 4.5 `settlement_items`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| settlement_id | BIGINT | — | `settlements.id` | No | — | `ON DELETE CASCADE` | Batch |
| seller_earning_id | BIGINT | — | `seller_earnings.id` | No | — | `ON DELETE RESTRICT` | Ledger entry |
| amount_paise | BIGINT | — | — | No | — | — | Portion settled |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

Unique: `uq_settlement_items_pair UNIQUE (settlement_id, seller_earning_id)`, and `uq_settlement_items_earning UNIQUE (seller_earning_id)` so a ledger entry is settled at most once.

### 4.6 `commission_adjustments`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| seller_id | UUID | — | — | No | — | indexed | Seller |
| seller_order_id | UUID | — | — | No | — | indexed | Seller order |
| refund_id | UUID | — | — | Yes | NULL | — | Cause |
| adjustment_type | VARCHAR(24) | — | — | No | — | `CHECK (adjustment_type IN ('REFUND','CANCELLATION','GOODWILL','MANUAL'))` | Kind |
| amount_paise | BIGINT | — | — | No | — | `CHECK (amount_paise <> 0)` | Signed amount |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| reason | VARCHAR(255) | — | — | No | — | — | Justification |
| status | VARCHAR(10) | — | — | No | `'APPLIED'` | `CHECK (status IN ('PENDING','APPLIED','REVERSED'))` | State |
| created_by | UUID | — | — | Yes | NULL | — | Admin or NULL for system |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| applied_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Applied |

### 4.7 Business validations

1. One commission row per seller order.
2. Rule snapshot is immutable after creation.
3. Commission never exceeds gross and is never negative.
4. A ledger entry is settled at most once.
5. A settlement is paid only with a payment reference.
6. Reversals never exceed the original payable.
7. All amounts are integer paise; the settlement identity constraint holds at all times.

## 5. Entity relationship diagram

```mermaid
erDiagram
    COMMISSION_RULES ||--o{ SELLER_COMMISSIONS : "applied as"
    SELLER_COMMISSIONS ||--o{ SELLER_EARNINGS : "posts"
    SELLER_EARNINGS ||--o{ SETTLEMENT_ITEMS : "settled in"
    SETTLEMENTS ||--o{ SETTLEMENT_ITEMS : "contains"
    SELLER_COMMISSIONS ||--o{ COMMISSION_ADJUSTMENTS : "adjusted by"

    COMMISSION_RULES {
        bigint id PK
        uuid public_id UK
        varchar scope
        uuid category_id
        uuid seller_id
        int rate_bps
        timestamptz effective_from
    }
    SELLER_COMMISSIONS {
        bigint id PK
        uuid public_id UK
        uuid seller_order_id UK
        uuid seller_id
        bigint gross_amount_paise
        bigint commission_amount_paise
        varchar status
    }
    SELLER_EARNINGS {
        bigint id PK
        uuid public_id UK
        uuid seller_id
        uuid seller_order_id
        varchar entry_type
        bigint net_amount_paise
        varchar status
    }
    SETTLEMENTS {
        bigint id PK
        uuid public_id UK
        varchar settlement_number UK
        uuid seller_id
        bigint net_payable_paise
        varchar status
    }
    SETTLEMENT_ITEMS {
        bigint id PK
        bigint settlement_id FK
        bigint seller_earning_id FK
        bigint amount_paise
    }
    COMMISSION_ADJUSTMENTS {
        bigint id PK
        uuid public_id UK
        uuid seller_order_id
        varchar adjustment_type
        bigint amount_paise
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **18** (3 seller, 14 admin, 1 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/commissions/me` | Seller earnings summary | Yes | `SELLER` owner |
| 2 | GET | `/commissions/me/entries` | Seller ledger | Yes | `SELLER` owner |
| 3 | GET | `/settlements/me` | Seller settlement history | Yes | `SELLER` owner |
| 4 | GET | `/admin/commission-rules` | List rules | Yes | `commission.manage` |
| 5 | POST | `/admin/commission-rules` | Create rule | Yes | `commission.manage` |
| 6 | PUT | `/admin/commission-rules/{ruleId}` | Update rule (future-dated) | Yes | `commission.manage` |
| 7 | POST | `/admin/commission-rules/{ruleId}/deactivate` | Deactivate rule | Yes | `commission.manage` |
| 8 | GET | `/admin/commissions` | Platform commission list | Yes | `commission.manage` |
| 9 | GET | `/admin/commissions/{sellerOrderId}` | One seller-order commission | Yes | `commission.manage` |
| 10 | POST | `/admin/commission-adjustments` | Manual adjustment | Yes | `commission.manage` |
| 11 | GET | `/admin/settlements` | List settlements | Yes | `settlement.manage` |
| 12 | POST | `/admin/settlements` | Create batch | Yes | `settlement.manage` |
| 13 | GET | `/admin/settlements/{settlementId}` | Settlement detail | Yes | `settlement.manage` |
| 14 | POST | `/admin/settlements/{settlementId}/submit` | Submit for review | Yes | `settlement.manage` |
| 15 | POST | `/admin/settlements/{settlementId}/approve` | Approve | Yes | `settlement.manage` |
| 16 | POST | `/admin/settlements/{settlementId}/mark-paid` | Record external payment | Yes | `settlement.manage` |
| 17 | POST | `/admin/settlements/{settlementId}/cancel` | Cancel batch | Yes | `settlement.manage` |
| 18 | GET | `/internal/v1/commissions/by-seller-order/{sellerOrderId}` | Repair lookup | Yes | Service allowlist |

The seller-facing paths use `/me` so no seller ID is accepted from the client.

### 6.2 Create rule

`POST /api/v1/admin/commission-rules`

```json
{
  "scope": "CATEGORY",
  "categoryId": "7d8e9f00-1a2b-4c3d-9e4f-5a6b7c8d9e0f",
  "rateBps": 1200,
  "calculationBase": "ITEM_SUBTOTAL_AFTER_DISCOUNT",
  "minFeePaise": 500,
  "maxFeePaise": 50000,
  "effectiveFrom": "2026-12-15T00:00:00Z",
  "notes": "Apparel launch rate"
}
```

`201 Created`

```json
{
  "data": {
    "ruleId": "5a4b3c2d-1e0f-4a9b-8c7d-6e5f4a3b2c1d",
    "scope": "CATEGORY",
    "categoryId": "7d8e9f00-1a2b-4c3d-9e4f-5a6b7c8d9e0f",
    "rateBps": 1200,
    "calculationBase": "ITEM_SUBTOTAL_AFTER_DISCOUNT",
    "effectiveFrom": "2026-12-15T00:00:00Z",
    "status": "ACTIVE"
  }
}
```

Errors: `409 RULE_OVERLAP`, `422 INVALID_RULE_SCOPE`, `400 VALIDATION_ERROR`.

### 6.3 Seller earnings summary

`GET /api/v1/commissions/me`

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "currency": "INR",
    "pendingPaise": 0,
    "eligiblePaise": 224910,
    "settledPaise": 1049580,
    "adjustedPaise": -12495,
    "lifetimeGrossPaise": 1499400,
    "lifetimeCommissionPaise": 179928,
    "nextSettlement": null
  },
  "meta": { "correlationId": "..." }
}
```

### 6.4 Ledger

`GET /api/v1/commissions/me/entries?type=COMMISSION&page=0&size=20&sort=createdAt,desc`

```json
{
  "data": [
    {
      "entryId": "2b3c...",
      "sellerOrderId": "a1b2c3d4-...",
      "orderId": "3c9a8b7d-...",
      "entryType": "COMMISSION",
      "grossAmountPaise": 0,
      "commissionAmountPaise": 29988,
      "adjustmentAmountPaise": 0,
      "netAmountPaise": -29988,
      "status": "ELIGIBLE",
      "eligibleAt": "2026-12-10T14:00:00Z",
      "createdAt": "2026-12-08T10:01:15Z"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

### 6.5 Create settlement

`POST /api/v1/admin/settlements`

```json
{
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "periodStart": "2026-12-01",
  "periodEnd": "2026-12-15",
  "notes": "First cycle"
}
```

`201 Created`

```json
{
  "data": {
    "settlementId": "d4c3b2a1-0f9e-4d8c-9b7a-6f5e4d3c2b1a",
    "settlementNumber": "STL-2026-000007",
    "sellerId": "7b3e9c44-...",
    "status": "DRAFT",
    "grossAmountPaise": 1499400,
    "commissionAmountPaise": 179928,
    "adjustmentAmountPaise": -12495,
    "netPayablePaise": 1306977,
    "currency": "INR",
    "itemCount": 12
  }
}
```

Errors: `422 NOTHING_TO_SETTLE`, `409 EARNING_ALREADY_ALLOCATED`.

### 6.6 Mark paid

`POST /api/v1/admin/settlements/{settlementId}/mark-paid`

```json
{
  "paidAt": "2026-12-20T11:30:00Z",
  "paymentReference": "UTR20261220987123",
  "notes": "Bank transfer completed"
}
```

`200 OK` with `status: PAID`. All included ledger entries become `SETTLED` in the same transaction.

Errors: `409 INVALID_STATE_TRANSITION`, `400 VALIDATION_ERROR` (missing reference), `403 FORBIDDEN`.

### 6.7 Validation rules

| Field | Rule |
|---|---|
| `rateBps` | 0–5000 |
| `scope` | Enum; related ID required and the others forbidden |
| `effectiveFrom` | Not in the past for new rules `Proposed` |
| `amountPaise` (adjustment) | Non-zero; magnitude ≤ remaining payable+billed for the seller order |
| `paymentReference` | 6–64 characters |
| Pagination | Zero-based; `size ≤ 100` |

## 7. Kafka events

### 7.1 Produced

Topic `slicko.commission.commission.v1`, key = `sellerId`.

| Event | Trigger | Payload | Consumers |
|---|---|---|---|
| `COMMISSION_CALCULATED` | Commission posted | `sellerOrderId, sellerId, grossAmountPaise, commissionAmountPaise, rateBps, currency` | Notification (seller), Order (audit) |
| `COMMISSION_ADJUSTED` | Reversal or manual adjustment | `sellerOrderId, sellerId, adjustmentAmountPaise, reasonCode` | Notification, admin reporting |
| `SETTLEMENT_CREATED` | Batch created | `settlementId, settlementNumber, sellerId, netPayablePaise, period` | Notification |
| `SETTLEMENT_PAID` | Batch marked paid | `settlementId, sellerId, netPayablePaise, paidAt, paymentReference` | Notification |

### 7.2 Consumed

| Topic | Event | Effect |
|---|---|---|
| `slicko.order.order.v1` | `SELLER_ORDER_CONFIRMED` | Calculate and post commission |
| | `ORDER_COMPLETED` / seller-order delivered status | Mark earnings eligible |
| | `ORDER_CANCELLED` | Post a cancellation reversal for the affected seller order |
| `slicko.payment.payment.v1` | `REFUND_COMPLETED` | Post a refund reversal proportional to the refunded amount |
| `slicko.seller.seller.v1` | `SELLER_SUSPENDED`, `SELLER_DEACTIVATED` | Block new settlement creation for the seller; existing earnings stay payable unless policy says otherwise (PD-09) |

Idempotency: `seller_order_id` unique on commissions; ledger uniqueness per `(seller_order_id, entry_type, reference_id)`; `processed_events` for all consumers.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Order | `GET /internal/v1/orders/seller-orders/{id}` | Repair/verify amounts when an event payload is insufficient | Retry; alert |
| Inbound | Order, Payment | Events | Accrual, eligibility, reversal | Retry then DLT |
| Inbound | Admin portal | Rule and settlement APIs | Operations | UI error |
| Inbound | Seller portal | Earnings APIs | Transparency | UI error |
| Outbound | Notification | Events | Earnings and settlement emails | Not blocking |

Commission deliberately does not call Payment to compute anything; the refund amount arrives in the event, and the commission portion is derived from the stored commission row.

## 9. Security

| Concern | Rule |
|---|---|
| Seller isolation | Seller endpoints resolve `sellerId` from the token; no seller ID parameter |
| Admin rights | `commission.manage` for rules and adjustments; `settlement.manage` for batches; `SUPPORT` read-only or none |
| Segregation of duties | The approver of a settlement must differ from its creator `Proposed` |
| Money integrity | Integer paise, checked identities, unique settlement allocation |
| Rule tampering | Only admins can create rules; every change audited with actor and notes |
| Sensitive data | No bank details stored; only a payment reference string |
| Audit | Rule changes, adjustments, settlement transitions and payments recorded with actor and timestamp |

## 10. Business workflows and state transitions

### 10.1 Commission calculation

```mermaid
sequenceDiagram
    autonumber
    participant O as Order
    participant K as Kafka
    participant C as Commission
    participant D as commission_db
    O->>K: SELLER_ORDER_CONFIRMED
    K->>C: deliver
    C->>D: insert processed_events
    C->>C: resolve rule (seller > category > global, latest effective)
    C->>C: compute base, commission, apply min/max caps
    C->>D: insert seller_commissions (unique seller_order_id) + rule_snapshot
    C->>D: insert SALE and COMMISSION ledger entries
    C->>D: outbox COMMISSION_CALCULATED
    Note over C: duplicate delivery hits the unique constraint and is skipped
```

### 10.2 Refund reversal

```mermaid
flowchart TD
    A["REFUND_COMPLETED sellerOrderId + amount"] --> B{"commission exists?"}
    B -- No --> C["Record + alert for reconciliation"]
    B -- Yes --> D["refundedRatio = refund / sellerOrderTotal"]
    D --> E["reversedCommission = round(commission * ratio)"]
    E --> F["Insert commission_adjustment (negative)"]
    F --> G["Insert REFUND_REVERSAL ledger entry"]
    G --> H{"fully reversed?"}
    H -- Yes --> I["commission status REVERSED"]
    H -- No --> J["commission status ADJUSTED"]
    I --> K["COMMISSION_ADJUSTED"]
    J --> K
```

### 10.3 Settlement state model

```mermaid
stateDiagram-v2
    [*] --> DRAFT: batch created
    DRAFT --> PENDING_REVIEW: submit
    DRAFT --> CANCELLED: cancel
    PENDING_REVIEW --> APPROVED: approve
    PENDING_REVIEW --> DRAFT: return for changes (Proposed)
    PENDING_REVIEW --> CANCELLED: cancel
    APPROVED --> PAID: mark paid with reference
    APPROVED --> FAILED: transfer failed
    FAILED --> APPROVED: retry
    PAID --> [*]
    CANCELLED --> [*]
```

### 10.4 Failure handling

| Failure | Behaviour |
|---|---|
| No applicable rule | Commission is not posted; alert; an admin creates a rule and a repair job recalculates |
| Duplicate confirmation event | Unique constraint prevents a second commission; event marked processed |
| Refund for an unknown seller order | Stored as an operational exception; no ledger entry invented |
| Settlement paid twice | `PAID` is terminal; a second call returns `409` |
| Seller suspended with an approved settlement | Settlement remains payable unless finance cancels it; documented as policy (PD-09) |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Basis-point maths; rounding; base selection; rule precedence; cap and floor; reversal ratio |
| Service | Confirm → calculate; duplicate confirm; delivered → eligible; refund → reversal; full reversal; settlement create → submit → approve → paid |
| Controller | All 18 endpoints; seller isolation; admin permissions; segregation of duties; state transitions |
| Repository | Unique `seller_order_id`; one settlement per ledger entry; settlement identity check; open-rule uniqueness |
| Integration | Flyway from empty; outbox with ledger posting; transaction rollback on partial failure |
| Concurrency | Two confirmations for the same seller order; two settlements racing for the same entries |
| Security | Seller cannot read another seller's ledger; `SUPPORT` cannot approve; manual adjustment requires a permission |
| Negative | Rule overlap; settlement with no eligible entries; mark paid without reference; adjust beyond payable |
