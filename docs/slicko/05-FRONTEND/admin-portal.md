# Admin Portal (Angular)

**Application:** `slicko-admin` · **Primary users:** `ADMIN`, `SUPER_ADMIN`, `SUPPORT` (read-only scope)

**Purpose:** operate the marketplace — approve sellers, moderate products, oversee orders, handle refunds, configure commission and run settlements.

> **Design status:** the supplied design reference names an admin dashboard but the file was not available. The dashboard's visual composition is `UI Design Pending`. Operational screens that the design does not evidence are marked `Proposed Screen – UI Design Pending`.

**Related:** [seller-service](../02-SERVICE-DOCUMENTATION/seller-service.md) · [catalog-service](../02-SERVICE-DOCUMENTATION/catalog-service.md) · [order-service](../02-SERVICE-DOCUMENTATION/order-service.md) · [payment-service](../02-SERVICE-DOCUMENTATION/payment-service.md) · [commission-service](../02-SERVICE-DOCUMENTATION/commission-service.md)

## Table of contents

1. [Application structure](#1-application-structure)
2. [Routing and permissions](#2-routing-and-permissions)
3. [Permission model in the UI](#3-permission-model-in-the-ui)
4. [Screen specifications](#4-screen-specifications)
5. [Destructive and financial actions](#5-destructive-and-financial-actions)
6. [API dependency map](#6-api-dependency-map)
7. [Open questions](#7-open-questions)

---

## 1. Application structure

```text
frontend/
└── admin-portal/
    └── src/app/
        ├── core/      (auth, permission service, interceptors, guards)
        ├── shared/    (data table, filters, dialogs, audit note, status badges)
        ├── layout/    (admin shell: sidebar, breadcrumb, environment banner)
        ├── features/
        │   ├── dashboard/
        │   ├── sellers/       (queue, detail, documents, decisions)
        │   ├── products/      (moderation queue, detail, decision)
        │   ├── catalog/       (categories, brands)
        │   ├── customers/     (search, detail)
        │   ├── orders/        (search, detail, cancellation)
        │   ├── refunds/       (refund and return queues)
        │   ├── payments/      (payment search, webhook evidence)
        │   ├── commission/    (rules, commissions, adjustments)
        │   ├── settlements/   (batches, review, mark paid)
        │   ├── operations/    (shipments, pincodes)
        │   └── administration/ (roles and permissions)
        ├── data-access/
        ├── models/
        ├── app.routes.ts
        └── app.config.ts
```

## 2. Routing and permissions

| Route | Screen | Required permission |
|---|---|---|
| `/dashboard` | Dashboard | any admin role |
| `/sellers` | Seller queue | `seller.review` |
| `/sellers/:sellerId` | Seller detail and decision | `seller.review` (read), `seller.approve` (decide) |
| `/products` | Moderation queue | `product.moderate` |
| `/products/:productId` | Product moderation detail | `product.moderate` |
| `/catalog/categories` | Categories | `catalog.manage` |
| `/catalog/brands` | Brands | `catalog.manage` |
| `/customers` | Customer search | `customer.read` |
| `/orders` | Order search | `order.read.all` |
| `/orders/:orderId` | Order detail | `order.read.all`; cancel needs `order.cancel.any` |
| `/refunds` | Refund and return queues | `refund.approve` |
| `/payments` | Payment search | `order.read.all` |
| `/commission/rules` | Commission rules | `commission.manage` |
| `/commission/commissions` | Commission list | `commission.manage` |
| `/settlements` | Settlements | `settlement.manage` |
| `/operations/shipments` | Shipments | `order.cancel.any` |
| `/operations/pincodes` | Serviceable pincodes | `order.cancel.any` |
| `/administration/roles` | Roles and permissions | `role.manage` |

`permissionGuard` reads `permissions` from `GET /api/v1/auth/me` and hides routes the user cannot use. The API enforces the same rules independently; the UI never relies on hidden routes for security.

## 3. Permission model in the UI

| Role | Sees | Can act on |
|---|---|---|
| `SUPER_ADMIN` | Everything | Everything, including roles and permissions |
| `ADMIN` | Everything except role administration | Seller decisions, product moderation, catalogue, orders, refunds, commission, settlements — subject to granted permissions |
| `SUPPORT` | Read-only customer, order, seller and shipment views | Nothing that changes state; no refund approval, no stock, no role or settlement action |

UI rules:

1. A hidden action must also be rejected by the API; the portal never becomes the security boundary.
2. Actions requiring a permission show a disabled state with an explanation rather than disappearing silently, so a support user understands the limit.
3. Every state-changing action shows the acting admin in the confirmation step and records a reason where the API requires one.
4. Financial actions always require an explicit confirmation with the amount and the affected seller or order.

## 4. Screen specifications

### 4.1 Dashboard

| Aspect | Detail |
|---|---|
| Purpose | Give operations a working overview |
| Route | `/dashboard` |
| Components | `KpiTiles`, `PendingQueues`, `RecentActivity`, `AlertPanel` |
| UI elements | Sellers awaiting review, products awaiting moderation, orders placed today, refunds awaiting action, settlements in review, failed notifications `UI Design Pending` |
| User actions | Jump into a queue |
| Loading | Tile skeletons |
| Empty | Zero-states with a link to the queue |
| Error | Tile-level fallback |
| APIs | `GET /admin/sellers?status=PENDING_APPROVAL`, `GET /admin/products?status=PENDING_APPROVAL`, `GET /admin/orders`, `GET /admin/refunds`, `GET /admin/settlements` |
| Design | The dashboard exists in the design reference (per the guide) but its layout is `UI Design Pending` |

### 4.2 Seller queue and decision

| Aspect | Detail |
|---|---|
| Purpose | Review applications and decide accurately |
| Route | `/sellers`, `/sellers/:sellerId` |
| Components | `SellerTable`, `FilterBar`, `SellerProfilePanel`, `DocumentViewer`, `DecisionPanel`, `HistoryTimeline` |
| UI elements | Applicant name, business type, submitted date, document states, GSTIN/PAN, address, decision actions |
| User actions | Open a document, verify or reject a document, approve, reject with reason, suspend, reinstate, deactivate |
| Forms | Rejection reason code + note; suspension reason code + note |
| Loading | Skeleton; document viewer shows a signed-URL loading state |
| Empty | "No applications waiting" |
| Error | Decision errors explain the failed prerequisite |
| APIs | `/admin/sellers…`, document review, approve/reject/suspend/reinstate/deactivate |
| Auth | `seller.review` to read, `seller.approve` to decide |

Rules shown to the reviewer: self-approval is impossible; required documents must be verified first; a rejection needs a reason the applicant will see; suspension blocks new selling but existing orders remain processable by default (PD-20).

### 4.3 Product moderation

| Aspect | Detail |
|---|---|
| Purpose | Keep the catalogue accurate and policy-compliant |
| Route | `/products`, `/products/:productId` |
| Components | `ModerationQueue`, `ProductPreview`, `ImageGallery`, `VariantTable`, `DecisionPanel`, `HistoryTimeline` |
| UI elements | Submitted products, seller, category, price range, images, attributes, previous decisions |
| User actions | Approve, reject with reason, deactivate platform-wide |
| Forms | Rejection reason code + note |
| Loading | Skeleton preview |
| Empty | "Nothing awaiting review" |
| Error | Decision failure explains a missing prerequisite |
| APIs | `GET /admin/products?status=PENDING_APPROVAL`, `POST /admin/products/{id}/approve`, `/reject`, `/deactivate` |
| Auth | `product.moderate` |

### 4.4 Catalogue administration

| Aspect | Detail |
|---|---|
| Purpose | Maintain categories and brands |
| Route | `/catalog/categories`, `/catalog/brands` |
| Components | `CategoryTree`, `CategoryForm`, `BrandTable`, `BrandForm` |
| UI elements | Tree with depth limit, active toggle, slug, sort order |
| User actions | Create, edit, activate or deactivate |
| Forms | Name, slug, parent, description, order |
| Error | Duplicate slug; cycle rejected; category with active products cannot be deactivated |
| APIs | `POST/PUT /admin/categories`, `POST/PUT /admin/brands` |
| Auth | `catalog.manage` |

### 4.5 Customer lookup

| Aspect | Detail |
|---|---|
| Purpose | Support a customer case |
| Route | `/customers`, `/customers/:customerId` |
| Components | `CustomerSearch`, `CustomerPanel`, `AddressList`, `RecentOrders` |
| UI elements | Contact details, addresses, recent orders, account status |
| User actions | Search, copy contact details, open an order |
| Loading | Skeleton |
| Empty | "No customers match" |
| Error | Inline retry |
| APIs | `GET /admin/customers?query=`, `GET /admin/customers/{id}` |
| Auth | `customer.read` |

`SUPPORT` sees contact data but not payment instrument details; every read is audited by the API.

### 4.6 Order oversight

| Aspect | Detail |
|---|---|
| Purpose | Investigate and resolve order problems |
| Route | `/orders`, `/orders/:orderId` |
| Components | `OrderSearch`, `OrderDetailPanel`, `SellerOrderAccordion`, `PaymentPanel`, `TrackingPanel`, `AdminActionBar` |
| UI elements | Status per seller order, snapshots, payment state, refunds, shipments, history |
| User actions | Cancel an eligible seller order, open the related refund, copy identifiers for support |
| Forms | Cancellation reason |
| Loading | Skeleton |
| Empty | No results |
| Error | Inline retry |
| APIs | `GET /admin/orders`, `GET /admin/orders/{id}`, `POST /admin/orders/{id}/cancel` |
| Auth | `order.read.all`; `order.cancel.any` to act |

### 4.7 Refunds and returns

| Aspect | Detail |
|---|---|
| Purpose | Decide and track money returned to customers |
| Route | `/refunds` |
| Components | `RefundQueue`, `ReturnQueue`, `RefundDetail`, `DecisionDialog`, `PaymentEvidence` |
| UI elements | Requested amount, reason, order, seller, gateway refund status, attempts |
| User actions | Approve or reject a cancellation or return, retry a failed refund, open webhook evidence |
| Forms | Decision note; retry confirmation |
| Loading | Skeleton |
| Empty | "No refunds awaiting action" |
| Error | Over-refund and invalid-state errors explained |
| APIs | `GET /admin/refunds`, `GET /admin/cancellation-requests`, `GET /admin/return-requests`, decide endpoints, `POST /admin/payments/{id}/refunds` |
| Auth | `refund.approve` |

### 4.8 Payments

| Aspect | Detail |
|---|---|
| Purpose | Reconcile gateway money against orders |
| Route | `/payments` |
| Components | `PaymentTable`, `PaymentDetail`, `WebhookEventList`, `RefundSummary` |
| UI elements | Gateway IDs, amount, status, captured time, refunded total, webhook events with verification state |
| User actions | Search by gateway or order ID, inspect raw webhook payload |
| Loading | Skeleton |
| Empty | No results |
| Error | Inline retry |
| APIs | `GET /admin/payments` |
| Auth | `order.read.all`; raw payloads are admin-only |

### 4.9 Commission rules and commissions

| Aspect | Detail |
|---|---|
| Purpose | Configure rates and verify calculations |
| Route | `/commission/rules`, `/commission/commissions` |
| Components | `RuleTable`, `RuleForm`, `CommissionTable`, `RuleSnapshotView`, `AdjustmentDialog` |
| UI elements | Scope, rate in percent (converted from basis points for display), base, effective dates, status; commission rows with snapshot |
| User actions | Create or deactivate a rule, inspect a snapshot, post a manual adjustment |
| Forms | Scope and target, rate, base, caps, effective dates, notes |
| Error | Overlap rejected; invalid scope explained; rate range shown |
| APIs | `/admin/commission-rules…`, `GET /admin/commissions`, `POST /admin/commission-adjustments` |
| Auth | `commission.manage` |

Display rule: the UI shows percentages to the user but sends and receives basis points. Rounding is display-only.

### 4.10 Settlements

| Aspect | Detail |
|---|---|
| Purpose | Pay sellers accurately with evidence |
| Route | `/settlements`, `/settlements/:settlementId` |
| Components | `SettlementTable`, `CreateBatchDialog`, `SettlementDetail`, `LedgerItemsTable`, `MarkPaidDialog` |
| UI elements | Settlement number, seller, period, gross, commission, adjustments, net payable, status, payment reference |
| User actions | Create a batch, submit, approve, mark paid with reference, cancel |
| Forms | Seller and period; payment reference and paid date |
| Loading | Skeleton; totals computed by the API, not the UI |
| Empty | "No settlements yet" |
| Error | Nothing to settle; already allocated; invalid transition |
| APIs | `GET/POST /admin/settlements`, submit, approve, mark-paid, cancel |
| Auth | `settlement.manage` |

Rules shown: a second admin approves; marking paid requires a bank reference; a paid settlement cannot be edited.

### 4.11 Operations: shipments and pincodes

| Aspect | Detail |
|---|---|
| Purpose | Run platform-arranged fulfilment and serviceability |
| Route | `/operations/shipments`, `/operations/pincodes` |
| Components | `ShipmentTable`, `ShipmentForm`, `TrackingEntry`, `PincodeTable`, `PincodeForm` |
| UI elements | Shipments by status, carrier, tracking, actions; pincode list with expected days |
| User actions | Create a platform-arranged shipment, add tracking, advance status, upsert a pincode |
| Forms | Carrier, tracking, status, note; pincode, region, expected days |
| Error | Mode mismatch, invalid transition, duplicate open shipment |
| APIs | `/admin/shipments…`, `/admin/serviceable-pincodes…` |
| Auth | `order.cancel.any` |

### 4.12 Roles and permissions

| Aspect | Detail |
|---|---|
| Purpose | Administer privileged access safely |
| Route | `/administration/roles` |
| Components | `RoleTable`, `PermissionMatrix`, `AssignRoleDialog`, `AuditNote` |
| UI elements | Roles, permissions per role, users with admin roles |
| User actions | Create a role, adjust permissions, assign or remove an admin role with a reason |
| Forms | Role code and name; reason for assignment |
| Error | Last `SUPER_ADMIN` cannot be removed; `SUPER_ADMIN` required |
| APIs | `GET/POST /admin/roles`, `PUT /admin/users/{userId}/roles` |
| Auth | `role.manage` |

## 5. Destructive and financial actions

| Action | Confirmation | Audit |
|---|---|---|
| Approve/reject seller | Reason for rejection, summary of decision | Actor, reason, timestamp |
| Suspend seller | Reason code + note, effect summary | Actor, reason |
| Approve/reject product | Reason for rejection | Actor, reason |
| Cancel order | Scope, refund amount preview | Actor, reason |
| Approve refund or return | Amount, order, seller | Actor, note |
| Manual refund | Amount, payment, reason | Actor, reason |
| Create or deactivate commission rule | Effective date and scope summary | Actor, notes |
| Approve settlement | Totals and seller | Actor |
| Mark settlement paid | Payment reference and date | Actor, reference |
| Change admin roles | User, roles, reason | Actor, reason |

No action that moves money or changes seller status is available in a single click; each requires a confirmation dialog that states the consequence.

## 6. API dependency map

| Feature | Endpoints |
|---|---|
| Dashboard | seller, product, order, refund, settlement admin lists |
| Sellers | `/admin/sellers…` |
| Products | `/admin/products…` |
| Catalogue | `/admin/categories…`, `/admin/brands…` |
| Customers | `/admin/customers…` |
| Orders | `/admin/orders…`, `/admin/cancellation-requests…`, `/admin/return-requests…` |
| Payments and refunds | `/admin/payments…`, `/admin/refunds…` |
| Commission | `/admin/commission-rules…`, `/admin/commissions…`, `/admin/commission-adjustments` |
| Settlements | `/admin/settlements…` |
| Operations | `/admin/shipments…`, `/admin/serviceable-pincodes…` |
| Administration | `/admin/roles`, `/admin/users/{id}/roles` |

## 7. Open questions

| ID | Question | Status |
|---|---|---|
| PD-30 | Admin dashboard design not available; layout unconfirmed | `Pending Decision` |
| PD-09 | Settlement approval chain and required evidence | `Pending Decision` |
| PD-08 | Commission rate, base and precedence displayed to admins | `Pending Decision` |
| PD-11 | Cancellation cut-off shown to admins | `Pending Decision` |
| PD-12 | Return window and approval policy | `Pending Decision` |
| — | Whether `SUPPORT` may view raw webhook payloads | `Open – Proposed`: no |
| — | Whether admins need CSV export of settlements | `Not in MVP Scope` |
| — | Whether an audit viewer UI is required in the MVP | `Open – Proposed`: not in MVP; query logs instead |
