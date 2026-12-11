# 09 – Commission and Settlement APIs (`slicko-commission`)

Gateway routes: `Path=/api/v1/commissions/**` and `/api/v1/settlements/**` → `lb://slicko-commission`;
admin paths `/api/v1/admin/commissions/**`, `/api/v1/admin/commission-rules/**`,
`/api/v1/admin/commission-adjustments/**`, `/api/v1/admin/settlements/**`.

All responses use the shared envelope. Paged endpoints put page fields in `meta`.

## Seller endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | GET | `/api/v1/commissions/me` | SELLER | Earnings summary |
| 2 | GET | `/api/v1/commissions/me/entries` | SELLER | Ledger entries |
| 3 | GET | `/api/v1/settlements/me` | SELLER | Settlement history |

The seller id is resolved from the authenticated user via the seller service. The seller must
have an APPROVED seller account.

### 1. Earnings summary

`GET /api/v1/commissions/me` → `200`:

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "currency": "INR",
    "pendingPaise": 120000,
    "eligiblePaise": 350000,
    "settledPaise": 900000,
    "adjustedPaise": -25000,
    "lifetimeGrossPaise": 2000000,
    "lifetimeCommissionPaise": 200000,
    "nextSettlement": null
  }
}
```

`nextSettlement` is an object when a batch is open, otherwise null.

### 2. Ledger entries

`GET /api/v1/commissions/me/entries?type=SALE&settlementId=&from=&to=&page=0&size=20&sort=createdAt,desc`

`type` ∈ `SALE`, `COMMISSION`, `REFUND_REVERSAL`, `CANCELLATION_REVERSAL`, `ADJUSTMENT`,
`SETTLEMENT`. `from`/`to` are ISO instants. Sortable: `createdAt`, `netAmountPaise`.

Response:

```json
{
  "data": [
    {
      "entryId": "ee55...",
      "sellerOrderId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
      "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
      "entryType": "SALE",
      "grossAmountPaise": 249900,
      "commissionAmountPaise": 24990,
      "adjustmentAmountPaise": 0,
      "netAmountPaise": 224910,
      "status": "ELIGIBLE",
      "eligibleAt": "2026-12-11T09:00:00Z",
      "createdAt": "2026-12-10T09:00:00Z"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

`status` ∈ `PENDING`, `ELIGIBLE`, `SETTLED`, `REVERSED`.

Statuses: `200`, `401`, `403` (no seller account / not approved), `422`.

### 3. Settlement history

`GET /api/v1/settlements/me?page=0&size=20&sort=createdAt,desc` → `200` list of:

```json
{
  "settlementId": "ff66...",
  "settlementNumber": "STL-2026-0007",
  "sellerId": "7b3e...",
  "periodStart": "2026-12-01",
  "periodEnd": "2026-12-07",
  "status": "PAID",
  "grossAmountPaise": 1200000,
  "commissionAmountPaise": 120000,
  "adjustmentAmountPaise": 0,
  "netPayablePaise": 1080000,
  "currency": "INR",
  "itemCount": 22,
  "paidAt": "2026-12-09T10:00:00Z",
  "paymentReference": "UTR123456789"
}
```

`SettlementStatus` ∈ `DRAFT`, `PENDING_REVIEW`, `APPROVED`, `PAID`, `FAILED`, `CANCELLED`.

## Admin commission rules

Base: `/api/v1/admin/commission-rules`. Requires `commission.manage` (or ADMIN/SUPER_ADMIN).

| Method | Path | Notes |
|---|---|---|
| GET | `/api/v1/admin/commission-rules` | Filters: `scope`, `status`, `sellerId`, `categoryId`, `page`, `size`, `sort` |
| POST | `/api/v1/admin/commission-rules` | → 201 |
| PUT | `/api/v1/admin/commission-rules/{ruleId}` | Update |
| POST | `/api/v1/admin/commission-rules/{ruleId}/deactivate` | Deactivate |

Create/update body:

```json
{
  "scope": "SELLER",
  "categoryId": null,
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "rateBps": 1000,
  "calculationBase": "ITEM_SUBTOTAL_AFTER_DISCOUNT",
  "minFeePaise": 0,
  "maxFeePaise": 50000,
  "effectiveFrom": "2026-12-01T00:00:00Z",
  "effectiveTo": null,
  "notes": "Default seller rate"
}
```

- `scope` ∈ `GLOBAL`, `CATEGORY`, `SELLER` (precedence SELLER > CATEGORY > GLOBAL).
- `rateBps` 0–5000.
- `calculationBase` ∈ `ITEM_SUBTOTAL`, `ITEM_SUBTOTAL_AFTER_DISCOUNT`, `ITEM_TOTAL_WITH_TAX`.
- `effectiveFrom` null means "now".

Response:

```json
{
  "ruleId": "aa11...",
  "scope": "SELLER",
  "categoryId": null,
  "sellerId": "7b3e...",
  "rateBps": 1000,
  "calculationBase": "ITEM_SUBTOTAL_AFTER_DISCOUNT",
  "minFeePaise": 0,
  "maxFeePaise": 50000,
  "effectiveFrom": "2026-12-01T00:00:00Z",
  "effectiveTo": null,
  "status": "ACTIVE",
  "notes": "Default seller rate"
}
```

`RuleStatus` ∈ `ACTIVE`, `INACTIVE`. Statuses: `200/201`, `403`, `404`, `409`, `422`.

## Admin commissions

| Method | Path | Notes |
|---|---|---|
| GET | `/api/v1/admin/commissions` | Filters: `sellerId`, `status`, `from`, `to` |
| GET | `/api/v1/admin/commissions/{sellerOrderId}` | Detail |
| POST | `/api/v1/admin/commission-adjustments` | Manual correction → 201 |

`CommissionResponse`:

```json
{
  "commissionId": "bb22...",
  "sellerOrderId": "1a2b...",
  "orderId": "3c9a...",
  "sellerId": "7b3e...",
  "grossAmountPaise": 249900,
  "sellerOrderTotalPaise": 262395,
  "rateBps": 1000,
  "commissionAmountPaise": 24990,
  "currency": "INR",
  "status": "CALCULATED",
  "calculatedAt": "2026-12-10T09:05:00Z",
  "reversedAt": null,
  "ruleSnapshot": "{\"ruleId\":\"aa11\",\"rateBps\":1000}",
  "adjustments": []
}
```

`CommissionStatus` ∈ `CALCULATED`, `ADJUSTED`, `REVERSED`.
`GET /{sellerOrderId}` is keyed by the seller order public id.

Adjustment body:

```json
{
  "sellerOrderId": "1a2b...",
  "adjustmentType": "GOODWILL",
  "amountPaise": 5000,
  "reason": "Goodwill credit"
}
```

Positive pays the seller more, negative less. `adjustmentType` ∈ `REFUND`, `CANCELLATION`,
`GOODWILL`, `MANUAL`. `AdjustmentStatus` ∈ `PENDING`, `APPLIED`, `REVERSED`.

## Admin settlements

Base: `/api/v1/admin/settlements`. Requires `settlement.manage` (or ADMIN/SUPER_ADMIN).

| Method | Path | Notes |
|---|---|---|
| GET | `/` | Filters: `sellerId`, `status`, `from`, `to` |
| POST | `/` | Create batch → 201 |
| GET | `/{settlementId}` | Detail with ledger page |
| POST | `/{settlementId}/submit` | DRAFT → PENDING_REVIEW |
| POST | `/{settlementId}/approve` | PENDING_REVIEW → APPROVED |
| POST | `/{settlementId}/mark-paid` | APPROVED → PAID |
| POST | `/{settlementId}/cancel` | Cancel |
| POST | `/{settlementId}/return` | Return for changes |
| POST | `/{settlementId}/fail` | Mark failed with a reason |

Create body:

```json
{
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "periodStart": "2026-12-01",
  "periodEnd": "2026-12-07",
  "notes": "Weekly batch"
}
```

Mark paid body:

```json
{ "paidAt": "2026-12-09T10:00:00Z", "paymentReference": "UTR123456789", "notes": "Bank transfer" }
```

`paidAt` must be past or present. `paymentReference` 6–64 characters.

Fail body: `{ "reason": "Bank rejected the transfer" }` (max 255).

Detail response:

```json
{
  "data": {
    "settlement": { "settlementId": "ff66...", "status": "PENDING_REVIEW" },
    "items": [ { "entryId": "ee55...", "netAmountPaise": 224910 } ],
    "page": 0,
    "size": 20,
    "totalElements": 22,
    "totalPages": 2
  }
}
```

Settlement state machine: `DRAFT → PENDING_REVIEW → APPROVED → PAID`, with `FAILED` and
`CANCELLED` side states. `PAID` and `CANCELLED` are final.

Statuses: `200/201`, `403`, `404`, `409`, `422`.
