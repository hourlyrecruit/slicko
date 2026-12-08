# Seller Portal (Angular)

**Application:** `slicko-seller` · **Primary users:** approved `SELLER` accounts, plus applicants in the pending state

**Purpose:** let an approved seller manage their catalogue, stock, orders, fulfilment and earnings — and let an applicant see where their application stands.

> **Design status:** no seller-facing UI reference exists in any supplied document. **Every screen in this portal is `Proposed Screen – UI Design Pending`.** The business capabilities are confirmed; the screens that deliver them are a proposal for approval (PD-32).

**Related:** [seller-service](../02-SERVICE-DOCUMENTATION/seller-service.md) · [catalog-service](../02-SERVICE-DOCUMENTATION/catalog-service.md) · [inventory-service](../02-SERVICE-DOCUMENTATION/inventory-service.md) · [shipping-service](../02-SERVICE-DOCUMENTATION/shipping-service.md) · [commission-service](../02-SERVICE-DOCUMENTATION/commission-service.md)

## Table of contents

1. [Application structure](#1-application-structure)
2. [Routing and access control](#2-routing-and-access-control)
3. [The approval gate](#3-the-approval-gate)
4. [Screen specifications](#4-screen-specifications)
5. [State conventions](#5-state-conventions)
6. [API dependency map](#6-api-dependency-map)
7. [Validation rules](#7-validation-rules)
8. [Open questions](#8-open-questions)

---

## 1. Application structure

```text
frontend/
└── seller-portal/
    └── src/app/
        ├── core/      (auth, sellerContext signal, interceptors, guards)
        ├── shared/    (tables, forms, status badges, empty states, file upload)
        ├── layout/    (seller shell: nav, store status banner, user menu)
        ├── features/
        │   ├── onboarding/     (application form, status, documents)
        │   ├── dashboard/      (summary tiles, alerts)
        │   ├── products/       (list, create, edit, variants, images, submit)
        │   ├── inventory/      (stock list, adjust, movements)
        │   ├── orders/         (seller orders, detail, pack, ship)
        │   ├── fulfilment/     (shipment creation, tracking entry)
        │   ├── earnings/       (summary, ledger, settlements)
        │   └── settings/       (business profile, documents)
        ├── data-access/
        ├── models/
        ├── app.routes.ts
        └── app.config.ts
```

## 2. Routing and access control

| Route | Screen | Guard |
|---|---|---|
| `/apply` | Seller application | `authGuard` |
| `/application-status` | Pending/rejected status | `authGuard` |
| `/dashboard` | Dashboard | `sellerGuard` |
| `/products` | Product list | `sellerGuard` |
| `/products/new` | Create product | `sellerGuard` |
| `/products/:productId` | Edit product | `sellerGuard` |
| `/inventory` | Stock list | `sellerGuard` |
| `/inventory/:sku` | Stock detail and movements | `sellerGuard` |
| `/orders` | Seller order list | `sellerGuard` |
| `/orders/:sellerOrderId` | Seller order detail | `sellerGuard` |
| `/orders/:sellerOrderId/ship` | Create shipment | `sellerGuard` |
| `/earnings` | Earnings summary | `sellerGuard` |
| `/earnings/ledger` | Ledger | `sellerGuard` |
| `/settlements` | Settlement history | `sellerGuard` |
| `/settings` | Business profile | `sellerGuard` |

`sellerGuard` requires an access token **and** `sellerStatus === 'APPROVED'` from `GET /api/v1/sellers/me`. It does not trust a cached role alone:

| Seller state | Result |
|---|---|
| `PENDING_APPROVAL` | Redirect to `/application-status` |
| `REJECTED` | Redirect to `/application-status` with the reason |
| `SUSPENDED` | Allow read-only access to orders and earnings, block catalogue and fulfilment writes, show a suspension banner |
| `DEACTIVATED` | Block the portal with an explanatory screen |
| No seller record | Redirect to `/apply` |

The portal re-checks status on every navigation and after a `403` from any write, so a suspension takes effect without waiting for token expiry.

## 3. The approval gate

The portal is explicit about the rule that only approved sellers can sell:

1. An authenticated user without a seller record is routed to `/apply`.
2. The application form collects business details and documents and submits once.
3. While `PENDING_APPROVAL`, every selling route redirects to the status screen. The status screen shows submission date, document states and what happens next.
4. On rejection, the screen shows the coded reason and the free-text note, and offers re-application after the fields are corrected.
5. On approval, the portal unlocks; the first visit shows a short checklist (add stock, publish a product).
6. On suspension, writes are blocked and the reason is shown; existing orders remain visible.

## 4. Screen specifications

All screens are `Proposed Screen – UI Design Pending`.

### 4.1 Seller application

| Aspect | Detail |
|---|---|
| Purpose | Collect the business identity and documents for admin review |
| Route | `/apply` |
| Components | `ApplicationForm`, `DocumentUploader`, `DocumentList`, `SubmitBar` |
| UI elements | Business fields, address, document upload per type, guidance on required documents |
| User actions | Upload documents, submit, save draft `Proposed` |
| Forms | Business name, legal name, type, contact email/phone, GSTIN, PAN, address, turnover, category focus |
| Loading | Upload progress per file; disabled submit while uploading |
| Empty | No documents yet, with required markers |
| Error | Field errors; unsupported file type or size; duplicate pending application |
| APIs | `POST /api/v1/sellers/apply`, `POST /sellers/me/documents`, `GET /sellers/me` |
| Auth | Required |
| Navigation | → application status |

Document rules surfaced in the UI: PDF/JPEG/PNG, max 10 MB, at least one identity document (PD-19 confirms the final required set).

### 4.2 Application status

| Aspect | Detail |
|---|---|
| Purpose | Show where the application stands without implying a decision |
| Route | `/application-status` |
| Components | `StatusPanel`, `DocumentReviewList`, `DecisionReason`, `ReapplyAction` |
| UI elements | Status badge, submitted date, document states, rejection reason when present |
| User actions | Withdraw a pending application, re-apply after rejection, upload corrected documents |
| Loading | Skeleton |
| Empty | Not applicable |
| Error | Inline retry |
| APIs | `GET /api/v1/sellers/me`, `POST /sellers/me/application/withdraw` |
| Auth | Required |

### 4.3 Dashboard

| Aspect | Detail |
|---|---|
| Purpose | One glance at what needs attention |
| Route | `/dashboard` |
| Components | `MetricTiles`, `ActionQueue`, `RecentOrders`, `LowStockList` |
| UI elements | Orders to pack, low-stock SKUs, pending products, current payable balance |
| User actions | Jump to an order, restock an SKU, finish a draft product |
| Loading | Tile skeletons |
| Empty | New-seller checklist instead of empty tiles |
| Error | Tile-level fallback |
| APIs | `GET /seller-orders?status=CONFIRMED`, `GET /inventory?lowStock=true`, `GET /seller/products?status=DRAFT`, `GET /commissions/me` |
| Auth | `sellerGuard` |

### 4.4 Product list

| Aspect | Detail |
|---|---|
| Purpose | Manage the catalogue and see moderation state |
| Route | `/products?status=&query=&page=` |
| Components | `ProductTable`, `StatusBadge`, `BulkActions` (limited), `EmptyState` |
| UI elements | Image thumbnail, name, SKU count, price range, status, updated date, actions |
| User actions | Create, edit, submit, deactivate, reactivate, filter |
| Loading | Table skeleton |
| Empty | "No products yet" with a create action |
| Error | Inline retry |
| APIs | `GET /api/v1/seller/products`, `POST /seller/products/{id}/submit`, `DELETE /seller/products/{id}` |
| Auth | `sellerGuard` |
| Navigation | → product editor |

### 4.5 Product editor

| Aspect | Detail |
|---|---|
| Purpose | Create or edit a product, variants, images and attributes |
| Route | `/products/new`, `/products/:productId` |
| Components | `ProductForm`, `VariantEditor`, `ImageManager`, `AttributeEditor`, `ModerationPanel` |
| UI elements | Basic details, category and brand pickers, variants table with SKU/price/MRP, image grid with ordering and primary selection, attributes |
| User actions | Save draft, add/remove variant, upload and reorder images, submit for review |
| Forms | Name, description, category, brand, tax code, returnable, variants, attributes |
| Loading | Per-section save states |
| Empty | New product starts with one empty variant row |
| Error | Field errors; SKU duplicate surfaced on the variant row; price-above-MRP blocked inline |
| APIs | `POST /seller/products`, `PUT /seller/products/{id}`, `POST/PUT/DELETE …/variants…`, `POST/DELETE …/images…`, `PUT …/images/order`, `POST …/submit` |
| Auth | `sellerGuard` |

Behaviour: the editor is read-only while `PENDING_APPROVAL`; a rejected product shows the rejection reason at the top and allows edits before resubmission.

### 4.6 Inventory

| Aspect | Detail |
|---|---|
| Purpose | Keep stock accurate per SKU |
| Route | `/inventory`, `/inventory/:sku` |
| Components | `StockTable`, `AdjustDialog`, `MovementTable`, `LowStockFilter` |
| UI elements | SKU, product, on-hand, reserved, available, threshold, last movement |
| User actions | Create a stock record, adjust with a reason, view movements, filter low stock |
| Forms | Delta, reason code, note |
| Loading | Table skeleton |
| Empty | SKUs without stock records are listed with a "create stock" action |
| Error | Adjustment rejected when it would go below reserved |
| APIs | `GET /api/v1/inventory`, `POST /inventory`, `POST /inventory/{sku}/adjust`, `GET /inventory/{sku}/movements` |
| Auth | `sellerGuard` |

### 4.7 Seller orders

| Aspect | Detail |
|---|---|
| Purpose | Fulfil confirmed orders correctly and on time |
| Route | `/orders?status=&page=`, `/orders/:sellerOrderId` |
| Components | `OrderTable`, `OrderDetailPanel`, `ItemList`, `AddressCard`, `StatusStepper`, `PackAction`, `ShipAction` |
| UI elements | Seller order number, parent order reference, status, items, delivery address, fulfilment type, action buttons |
| User actions | Mark processing, mark packed, create shipment, cancel before packing |
| Forms | Carrier and tracking on shipment creation; cancellation reason |
| Loading | Skeleton with disabled actions |
| Empty | "No orders yet" |
| Error | Invalid transition explained; concurrent update prompts a refresh |
| APIs | `GET /api/v1/seller-orders`, `GET /seller-orders/{id}`, `PATCH /seller-orders/{id}/status`, `POST /seller-orders/{id}/cancel` |
| Auth | `sellerGuard` |

Rules shown in the UI: `SHIPPED` and later are driven by shipping, not by the seller; cancellation is available only before `PACKED`; the address is the snapshot from the order, not the customer's current address.

### 4.8 Shipment creation and tracking

| Aspect | Detail |
|---|---|
| Purpose | Record dispatch for seller-fulfilled orders |
| Route | `/orders/:sellerOrderId/ship` |
| Components | `ShipmentForm`, `CarrierSelect`, `TrackingTimeline`, `DispatchAction` |
| UI elements | Fulfilment type indicator, carrier, tracking number, tracking URL, estimated delivery, timeline |
| User actions | Create shipment, save tracking, dispatch, add a tracking event |
| Forms | Carrier 2–80, tracking 4–64 alphanumeric with dashes |
| Loading | Submit spinner |
| Empty | Timeline empty until the first event |
| Error | Platform-arranged orders show "handled by Slicko logistics" and hide the form |
| APIs | `POST /api/v1/shipments`, `PATCH /shipments/{id}`, `POST /shipments/{id}/dispatch`, `POST /shipments/{id}/tracking` |
| Auth | `sellerGuard` |

### 4.9 Earnings and settlements

| Aspect | Detail |
|---|---|
| Purpose | Show what has been earned, what is payable and what has been paid |
| Route | `/earnings`, `/earnings/ledger`, `/settlements` |
| Components | `EarningsTiles`, `LedgerTable`, `SettlementTable`, `CommissionNote` |
| UI elements | Pending, eligible, settled and adjusted totals; ledger entries with type and amounts; settlement batches with status and payment reference |
| User actions | Filter by period and type, open a settlement |
| Loading | Tile and table skeletons |
| Empty | "No earnings yet" |
| Error | Inline retry |
| APIs | `GET /api/v1/commissions/me`, `GET /commissions/me/entries`, `GET /settlements/me` |
| Auth | `sellerGuard` |

The screen states plainly that payouts are processed outside the platform and that a settlement marked paid includes a bank reference. No payout button exists.

### 4.10 Settings

| Aspect | Detail |
|---|---|
| Purpose | Maintain business contact details and documents |
| Route | `/settings` |
| Components | `BusinessProfileForm`, `DocumentManager`, `FulfilmentNote` |
| UI elements | Business fields (read-only where change requires review), document list and states |
| User actions | Update contact details, upload a new document |
| Forms | Contact fields validated as in the application |
| Loading | Inline save state |
| Error | Field errors; blocked change explains the review requirement |
| APIs | `GET/PUT /api/v1/sellers/me`, `POST /sellers/me/documents`, `GET /sellers/me/documents` |
| Auth | `sellerGuard` |

## 5. State conventions

| State | Pattern |
|---|---|
| Loading | Skeletons sized to the table or tile layout |
| Empty | Specific copy plus the action that fixes it |
| Error | Inline retry; never a blank screen |
| Read-only | Suspended or pending states show a banner and disable writes with a reason |
| Concurrency | `409` on edit prompts "this changed elsewhere; reload" |
| Money | Paise integers formatted at render; the seller never sends amounts |

## 6. API dependency map

| Feature | Endpoints |
|---|---|
| Onboarding | `/sellers/apply`, `/sellers/me`, `/sellers/me/documents`, `/sellers/me/application/withdraw` |
| Products | `/seller/products…`, variants, images, submit |
| Inventory | `/inventory…`, adjust, movements |
| Orders | `/seller-orders…`, status, cancel |
| Shipping | `/shipments…`, dispatch, tracking |
| Earnings | `/commissions/me`, `/commissions/me/entries`, `/settlements/me` |
| Settings | `/sellers/me`, documents |
| Notifications | `/notifications`, `/notification-preferences` |

## 7. Validation rules

| Field | Rule |
|---|---|
| Business name | 2–120 |
| GSTIN | 15 characters matching the GST pattern when provided |
| PAN | 10 characters matching the PAN pattern when provided |
| Document | PDF/JPEG/PNG, ≤ 10 MB, max 10 per seller |
| Product name | 2–200 |
| SKU | `^[A-Z0-9][A-Z0-9-]{2,63}$`, unique platform-wide |
| Price | > 0 and ≤ MRP |
| Image | JPEG/PNG/WebP, ≤ 5 MB, max 10 per product, exactly one primary |
| Stock delta | Non-zero; result ≥ reserved |
| Tracking number | 4–64, alphanumeric with dashes |
| Cancellation reason | Required from the allowlist |

## 8. Open questions

| ID | Question | Status |
|---|---|---|
| PD-32 | No seller UI reference exists; these screens need approval | `Pending Decision` |
| PD-15 | Who decides seller-fulfilled versus platform-arranged per seller | `Pending Decision` |
| PD-16 | Dispatch SLA and its consequences | `Pending Decision` |
| PD-19 | Required document set | `Pending Decision` |
| PD-20 | Whether a suspended seller must still fulfil existing orders | `Open – Proposed` |
| PD-09 | Settlement cadence shown to the seller | `Pending Decision` |
| — | Whether sellers need bulk stock CSV import | `Not in MVP Scope` |
| — | Whether sellers see customer phone numbers for delivery calls | `UI Design Pending` / policy open |
