# 14 — Commission Service Testing

## Service overview

The commission service owns commission rules, per-seller-order commission calculation,
seller earnings ledger, manual adjustments and settlement lifecycle (draft → review →
approve → paid). Calculations are event-driven: a confirmed seller order creates a commission
record from the matched rule; refunds/cancellations reverse it.

- **Port:** 8089. **Base URL (direct):** `http://localhost:8089`
- **Swagger UI:** `http://localhost:8089/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8089/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/commissions/**`, `/api/v1/settlements/**`, `/api/v1/admin/commissions/**`, `/api/v1/admin/commission-rules/**`, `/api/v1/admin/commission-adjustments/**`, `/api/v1/admin/settlements/**`)

## Dependencies

- Postgres (commission database): `commission_rules`, `seller_commissions`, `seller_earnings`, `commission_adjustments`, `settlements`, `settlement_items`, `outbox_events`. Migrations: `V1__init.sql`, `V2__seller_order_total_and_settlement_number.sql`, `V3__allow_total_below_commission_base.sql`.
- Kafka events: `SellerOrderConfirmedPayload` (orderId, sellerOrderId, sellerId, currency, subtotal/discount/tax/shipping/total paise, items[] with sku+categoryId), refund-completed and order-cancelled payloads.
- Dev event endpoints (`/api/v1/dev/events/**`, ADMIN/SUPER_ADMIN) inject these events without a full order flow — handy for isolated commission tests. They have **no gateway route**; test direct only.

## Authentication and permissions (`Access` constants in code)

- Seller endpoints (`/api/v1/commissions/me/**`, `/api/v1/settlements/me`): SELLER (`Access.SELLER`).
- Admin commission list/detail: `commission.read`.
- Admin adjustments + rules: `commission.manage`.
- Admin settlements (all): `settlement.manage`.
- Dev events: ADMIN or SUPER_ADMIN role.

## Enums (from code)

- `RuleScope`: `GLOBAL`, `CATEGORY`, `SELLER`. `CalculationBase`: `ITEM_SUBTOTAL`, `ITEM_SUBTOTAL_AFTER_DISCOUNT`. `RuleStatus` / `CommissionStatus` / `AdjustmentStatus` / `EarningStatus`: check Swagger schema for live values.
- `AdjustmentType` (schema), `EarningEntryType`: `SALE`, `COMMISSION`, `REFUND_REVERSAL`, `CANCELLATION_REVERSAL`, `ADJUSTMENT`, `SETTLEMENT`.
- `SettlementStatus`: `DRAFT`, `PENDING_REVIEW`, `APPROVED`, `PAID`, `FAILED`, `CANCELLED`.

## Test data needed

- Confirmed seller order (full chain through PAYMENT-API-002) **or** dev-event injection.
- Admin with `commission.manage` + `settlement.manage`; seller token.

---

## COMMISSION-API-001 — Create commission rule (admin)

- **Method / endpoint:** `POST /api/v1/admin/commission-rules`
- **Role / permission:** `commission.manage` (class-level).
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`RuleRequest`): scope required; categoryId/sellerId per scope; rateBps required 0–5000; minFeePaise/maxFeePaise positive-or-zero optional; effectiveFrom/effectiveTo optional instants; notes max 500:

```json
{ "scope": "GLOBAL", "rateBps": 500, "notes": "Local test 5% global rule" }
```

- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`RuleResponse`): `ruleId`, `scope`, `rateBps: 500`, `calculationBase`, `status`, effective window.
- **Database verification:** `commission_rules` row ACTIVE (record actual status value).
- **Business outcome:** New calculations use 5% until a more specific rule matches. Save `ruleId`.

Negative: rateBps 5001 → 422. scope `CATEGORY` without categoryId → 400/422 (record actual). CUSTOMER → 403.

## COMMISSION-API-002 — List commission rules (admin)

- **Method / endpoint:** `GET /api/v1/admin/commission-rules`
- **Role / permission:** `commission.manage`.
- **Expected status:** 200; includes COMMISSION-API-001 rule.

## COMMISSION-API-003 — Update commission rule (admin)

- **Method / endpoint:** `PUT /api/v1/admin/commission-rules/{ruleId}`
- **Role / permission:** `commission.manage`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** same `RuleRequest` shape. Example: change `rateBps` to 600.
- **Expected status:** 200 with updated `RuleResponse`.
- **Database verification:** row updated; already-calculated commissions unchanged (history is immutable).
- **Business outcome:** Future calculations use the new rate.

## COMMISSION-API-004 — Deactivate commission rule (admin)

- **Method / endpoint:** `POST /api/v1/admin/commission-rules/{ruleId}/deactivate`
- **Role / permission:** `commission.manage`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Preconditions:** Use a throwaway rule (create one for this test).
- **Expected status:** 200; rule status inactive (record actual). New calculations no longer match it.
- **Business outcome:** Rule retired without deleting history.

## COMMISSION-API-005 — Trigger calculation via dev event seller-order-confirmed

- **Method / endpoint:** `POST /api/v1/dev/events/seller-order-confirmed`
- **Role / permission:** ADMIN/SUPER_ADMIN role. **Direct service only (no gateway route).**
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`SellerOrderConfirmedPayload`):

```json
{
  "orderId": "<uuid>",
  "sellerOrderId": "<uuid>",
  "sellerId": "<seller-uuid>",
  "currency": "INR",
  "subtotalPaise": 10000,
  "discountPaise": 0,
  "taxPaise": 0,
  "shippingPaise": 0,
  "totalPaise": 10000,
  "items": [ { "sku": "STUB-SKU-RED", "categoryId": "<category-uuid>" } ]
}
```

- **Preconditions:** GLOBAL rule from COMMISSION-API-001 (500 bps).
- **Expected status:** 200 or 202 (record actual).
- **Database verification:** `seller_commissions` row: gross 10000, rateBps 500, commission 500 (5%), currency INR; `seller_earnings` ledger rows SALE + COMMISSION.
- **Business outcome:** Isolated calculation proven without checkout. Calculate expected: commission = round(base × rateBps / 10000) with min/max fee clamps if configured.

Negative: CUSTOMER → 403. Missing sellerOrderId → 422. (Real path: same event arrives from order outbox after PAYMENT-API-002; verify the real confirmed order also produced a commission row.)

## COMMISSION-API-006 — My earnings summary (seller)

- **Method / endpoint:** `GET /api/v1/commissions/me`
- **Role / permission:** SELLER.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Preconditions:** COMMISSION-API-005 (or a real confirmed order) for this seller.
- **Expected status:** 200.
- **Expected response** (`EarningsSummaryResponse`): `sellerId`, `currency`, `pendingPaise`, `eligiblePaise`, `settledPaise`, `adjustedPaise`, `lifetimeGrossPaise`, `lifetimeCommissionPaise`, `nextSettlement`.
- **Database verification:** lifetime gross = 10000 paise for the dev event; lifetime commission = 500.
- **Business outcome:** Seller sees pending earnings before settlement.

## COMMISSION-API-007 — My ledger entries (seller)

- **Method / endpoint:** `GET /api/v1/commissions/me/entries`
- **Role / permission:** SELLER.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Query parameters:** pagination/filters per schema.
- **Expected status:** 200; `LedgerEntryResponse` rows (`entryId`, `sellerOrderId`, `orderId`, `entryType`, `grossAmountPaise`, `commissionAmountPaise`, `adjustmentAmountPaise`, `netAmountPaise`, `status`, `eligibleAt`, `createdAt`) include SALE and COMMISSION entries.
- **Business outcome:** Ledger audit works. CUSTOMER token → 403.

## COMMISSION-API-008 — Admin list commissions

- **Method / endpoint:** `GET /api/v1/admin/commissions`
- **Role / permission:** `commission.read`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** `sellerId`, `status`, `from`, `to` (observed in controller), pagination per schema.
- **Expected status:** 200; includes the COMMISSION-API-005 calculation.
- **Authorization:** CUSTOMER/SELLER → 403.

## COMMISSION-API-009 — Admin commission detail

- **Method / endpoint:** `GET /api/v1/admin/commissions/{sellerOrderId}`
- **Role / permission:** `commission.read`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Path variables:** `sellerOrderId` (not commissionId — check schema).
- **Expected status:** 200 with `CommissionResponse` (`commissionId`, `sellerOrderId`, `orderId`, `sellerId`, `grossAmountPaise`, `sellerOrderTotalPaise`, `rateBps`, `commissionAmountPaise`, `currency`, `status`, `calculatedAt`, `reversedAt`, `ruleSnapshot`, `adjustments[]`).
- **Business outcome:** Rule snapshot proves which rule/rate produced the amount.

## COMMISSION-API-010 — Reversal via dev event refund-completed

- **Method / endpoint:** `POST /api/v1/dev/events/refund-completed`
- **Role / permission:** ADMIN/SUPER_ADMIN. Direct only.
- **Request body** (`RefundCompletedPayload`): `refundId`, `paymentId`, `orderId`, `sellerOrderId`, `amountPaise`, `currency`, `processedAt`.
- **Preconditions:** COMMISSION-API-005 calculation exists.
- **Expected:** 200/202; commission status reversed (record actual), `reversedAt` set, REFUND_REVERSAL ledger entry; seller summary lifetime commission drops (COMMISSION-API-006 re-check).
- **Business outcome:** Refund clawback proven. (Real path: PAYMENT-API-007 refund emits the same event.)

## COMMISSION-API-011 — Reversal via dev event order-cancelled

- **Method / endpoint:** `POST /api/v1/dev/events/order-cancelled`
- **Role / permission:** ADMIN/SUPER_ADMIN. Direct only.
- **Request body** (`OrderCancelledPayload`): `orderId`, `sellerOrderId`, `reasonCode`, `cancelledAmountPaise`.
- **Preconditions:** Fresh calculation (repeat COMMISSION-API-005 with new UUIDs).
- **Expected:** 200/202; CANCELLATION_REVERSAL entry; net earnings return to pre-calculation values.
- **Business outcome:** Cancellation clawback proven even without a shipped order.

## COMMISSION-API-012 — Delivered event (eligibility)

- **Method / endpoint:** `POST /api/v1/dev/events/delivered/{sellerOrderId}`
- **Role / permission:** ADMIN/SUPER_ADMIN. Direct only.
- **Expected:** 200/202 (record actual); ledger entries gain `eligibleAt` (settlement eligibility). Verify with COMMISSION-API-007.
- **Business outcome:** Earnings become settlement-eligible on delivery. (Real path: delivery event from order/shipping flow.)

## COMMISSION-API-013 — Create adjustment (admin)

- **Method / endpoint:** `POST /api/v1/admin/commission-adjustments`
- **Role / permission:** `commission.manage`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`AdjustmentRequest`): sellerOrderId required; adjustmentType required (`AdjustmentType` enum per schema); amountPaise required Long (sign per type — check schema); reason required max 255:

```json
{ "sellerOrderId": "<seller-order-uuid>", "adjustmentType": "MANUAL_CREDIT", "amountPaise": 200, "reason": "Goodwill adjustment" }
```

Use the exact `adjustmentType` value from the Swagger schema. If unsure, open the schema enum first — do not guess.
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`AdjustmentResponse`): `adjustmentId`, `sellerId`, `sellerOrderId`, `refundId`, `adjustmentType`, `amountPaise`, `currency`, `reason`, `status`, `createdAt`.
- **Database verification:** `commission_adjustments` row; ADJUSTMENT ledger entry; seller summary `adjustedPaise` moved.
- **Business outcome:** Manual correction applied on top of calculated commission. There is no adjustment reverse endpoint — a second opposite adjustment is the correction path (record if code forbids duplicates).

Negative: CUSTOMER → 403. Missing reason → 422.

## COMMISSION-API-014 — Create settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements`
- **Role / permission:** `settlement.manage` (class-level).
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`SettlementCreateRequest`): sellerId required; periodStart/periodEnd required dates; notes max 500 optional:

```json
{ "sellerId": "<seller-uuid>", "periodStart": "2026-12-01", "periodEnd": "2026-12-31", "notes": "December test settlement" }
```

- **Preconditions:** Eligible ledger entries exist for the seller/period (COMMISSION-API-012).
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`SettlementResponse`): `settlementId`, `settlementNumber`, `sellerId`, period, `status: DRAFT`, `grossAmountPaise`, `commissionAmountPaise`, `adjustmentAmountPaise`, `netPayablePaise`, `currency`, `itemCount`, `paidAt` null, `paymentReference` null.
- **Database verification:** `settlements` DRAFT row + `settlement_items` snapshot rows; amounts sum from ledger entries in period.
- **Business outcome:** Payout batch drafted. Empty period → zero settlement or rejection (record actual).

## COMMISSION-API-015 — List settlements (admin)

- **Method / endpoint:** `GET /api/v1/admin/settlements`
- **Role / permission:** `settlement.manage`.
- **Expected status:** 200; includes COMMISSION-API-014 settlement. Filters per schema.

## COMMISSION-API-016 — Settlement detail (admin)

- **Method / endpoint:** `GET /api/v1/admin/settlements/{settlementId}`
- **Role / permission:** `settlement.manage`.
- **Expected status:** 200 with `SettlementDetailResponse` (`settlement`, `items[]` ledger page, `page`, `size`, `totalElements`, `totalPages`).
- **Business outcome:** Item-level audit before approval.

## COMMISSION-API-017 — Submit settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/submit`
- **Role / permission:** `settlement.manage`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** `SettlementDecisionRequest` (`reason` max 255 optional) or empty per schema.
- **Expected:** 200; status `PENDING_REVIEW`. Submit again → 409 (record actual).

## COMMISSION-API-018 — Approve settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/approve`
- **Role / permission:** `settlement.manage`.
- **Expected:** 200; status `APPROVED`. Approve from DRAFT (skipping submit) → 409 (record actual).

## COMMISSION-API-019 — Mark settlement paid (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/mark-paid`
- **Role / permission:** `settlement.manage`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`MarkPaidRequest`): paidAt required past-or-present instant; paymentReference required 6–64 chars; notes max 500:

```json
{ "paidAt": "2026-12-11T10:00:00Z", "paymentReference": "UTR-TEST-123456" }
```

- **Expected:** 200; status `PAID`, `paidAt` + `paymentReference` saved; seller summary `settledPaise` increases, eligible decreases.
- **Database verification:** `settlements` row PAID; ledger SETTLEMENT entries.
- **Business outcome:** Payout recorded. There is no real bank transfer in this API — it records the reference only.

Negative: future paidAt → 422. Short reference → 422. Mark-paid from DRAFT → 409.

## COMMISSION-API-020 — Cancel settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/cancel`
- **Role / permission:** `settlement.manage`.
- **Preconditions:** Fresh DRAFT settlement.
- **Expected:** 200; status `CANCELLED`; items released back to eligible pool (verify via seller summary).

## COMMISSION-API-021 — Return settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/return`
- **Role / permission:** `settlement.manage`.
- **Preconditions:** APPROVED (not yet PAID) settlement.
- **Expected:** 200; status returns toward DRAFT/PENDING_REVIEW per code (record actual). Verify with COMMISSION-API-016.

## COMMISSION-API-022 — Fail settlement (admin)

- **Method / endpoint:** `POST /api/v1/admin/settlements/{settlementId}/fail`
- **Role / permission:** `settlement.manage`.
- **Preconditions:** APPROVED settlement (separate one).
- **Expected:** 200; status `FAILED` (record actual). Failed payout must not mark items settled.

## COMMISSION-API-023 — My settlements (seller)

- **Method / endpoint:** `GET /api/v1/settlements/me`
- **Role / permission:** SELLER.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; lists this seller's settlements with statuses (PAID one from COMMISSION-API-019 visible). Other seller's settlements invisible. CUSTOMER → 403.

## Internal endpoints (not customer APIs)

- `GET /internal/v1/commissions/by-seller-order/{sellerOrderId}`

Negative: seller/customer JWT without internal token → 401.

## Cleanup

Deactivate test rules (COMMISSION-API-004), cancel draft settlements, and delete local test rows
(`settlement_items`, `settlements`, `seller_earnings`, `seller_commissions`, `commission_adjustments`, `commission_rules`) in FK order on local stacks only.

## Known limitations

- `EarningEntryType` in code contains a duplicate `CANCELLATION_REVERSAL` constant — if Swagger shows it twice, record it as a code defect, not a test error.
- Settlements record payout references only; no bank integration (**PENDING**).
- Rule precedence (SELLER > CATEGORY > GLOBAL) must be confirmed from `ruleSnapshot` on COMMISSION-API-009 — do not assume order without reading the snapshot.
- Dev event endpoints bypass Kafka; always also verify one real order-driven calculation.
