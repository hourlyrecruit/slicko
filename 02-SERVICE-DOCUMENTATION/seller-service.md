# Seller Management Service

**Service:** `seller-service` · **Database:** `seller_db` · **Port (local):** 8083

**Purpose:** own the seller lifecycle from application to approval, suspension, reinstatement and deactivation, and be the authority on whether a seller may currently sell.

**Related:** [auth-service](auth-service.md) · [catalog-service](catalog-service.md) · [order-service](order-service.md) · [admin portal](../05-FRONTEND/admin-portal.md) · [database overview](../03-DATABASE-DESIGN/database-overview.md)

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

Gate access to selling. A customer applies, an admin reviews the business and its documents, and only an approved seller may create products, hold stock, receive orders and fulfil them. The service also records why a seller is in its current state, which is what makes suspension decisions defensible.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Application intake | Accept a seller application with business details and documents metadata |
| Document handling | Store document metadata and storage keys; support admin review outcomes |
| Review workflow | Approve, reject with reason, or request changes; record decisions |
| Status authority | Maintain the seller status and its full history |
| Eligibility | Answer "may this seller sell right now?" for the other services |
| Lifecycle events | Publish application, approval, rejection, suspension, reinstatement and deactivation events |
| Withdrawal | Allow an applicant to withdraw a pending application |

### 1.3 Scope

Included: application, documents metadata, review decisions, status history, eligibility, seller profile fields needed by other services (business name, contact details, fulfilment default).

Excluded: product catalogue (Catalog), stock (Inventory), commission rates for a specific seller (Commission rule scope, configured by admin), payout account and bank settlement execution (`Not in MVP Scope`), KYC verification against government APIs (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Auth | Identity of the applicant; role grant/revoke |
| Depends on | Object storage | Document bytes |
| Depended on by | Auth | Seller eligibility projection into the token |
| Depended on by | Catalog | Product creation/activation eligibility |
| Depended on by | Inventory | Stock creation/adjustment gating |
| Depended on by | Order | Checkout eligibility |
| Depended on by | Shipping | Fulfilment permission |
| Depended on by | Notification | Recipient details carried in events |

## 2. Functional requirements

### F-SELLER-01 — Submit application

| Aspect | Detail |
|---|---|
| Description | An authenticated customer applies to become a seller, supplying business identity and initial documents |
| Actors | Any authenticated user without an approved seller account |
| Preconditions | No application in `PENDING_APPROVAL`; seller is not already `APPROVED` |
| Main workflow | Validate → create or reuse the `sellers` row in `PENDING_APPROVAL` → create `seller_applications` row → attach document rows → commit with `SELLER_APPLICATION_SUBMITTED` outbox row |
| Validation | Business name 2–120; business type from the enum; GSTIN 15 chars matching the pattern if supplied; PAN 10 chars matching the pattern; contact email valid; at least one document of type `GST_CERTIFICATE` or `PAN_CARD` `Proposed`; address fields consistent with User Service rules |
| Outcome | `201` with `sellerId`, `applicationId`, status `PENDING_APPROVAL` |
| Failures | Existing pending application → `409 APPLICATION_ALREADY_PENDING`; already approved → `409 ALREADY_A_SELLER`; invalid GSTIN → `400 VALIDATION_ERROR`; missing required document → `422 REQUIRED_DOCUMENT_MISSING` |
| Business rules | Applying never grants selling rights. A rejected applicant may reapply after correcting the reason; a cooldown of 24 hours between rejections is `Proposed`. The seller `public_id` is stable across re-applications |

### F-SELLER-02 — Upload and manage documents

| Aspect | Detail |
|---|---|
| Description | Attach document metadata for uploaded files; list and remove documents that are not yet reviewed |
| Actors | Applicant (`SELLER` pending) or approved seller (for later updates) |
| Preconditions | Seller row belongs to the caller |
| Main workflow | Client uploads to object storage via a signed URL `Proposed` → posts metadata (type, key, file name, content type, size) → row inserted in `PENDING` → admin reviews |
| Validation | Allowed types: `GST_CERTIFICATE`, `PAN_CARD`, `BANK_PROOF`, `ADDRESS_PROOF`, `OTHER`; content type `application/pdf`, `image/jpeg`, `image/png`; max 10 MB `Proposed`; max 10 documents per seller |
| Outcome | `201` with document metadata |
| Failures | Unsupported type or size → `422 UNSUPPORTED_DOCUMENT`; limit reached → `422 DOCUMENT_LIMIT_REACHED`; not owner → `404` |
| Business rules | Removing a document that is `VERIFIED` requires an admin action, not a seller action. Document bytes are never served by this API directly; a short-lived signed URL is issued to an authorised reviewer |

### F-SELLER-03 — Read own seller profile and status

| Aspect | Detail |
|---|---|
| Description | The seller sees business details, current status, latest decision reason and document states |
| Actors | Applicant or seller (owner) |
| Outcome | `200` with profile, status, `fulfilmentType`, decision metadata |
| Failures | No seller record → `404 SELLER_NOT_FOUND` |
| Business rules | A rejected applicant sees the rejection reason and code. A suspended seller sees the suspension reason |

### F-SELLER-04 — Update seller profile

| Aspect | Detail |
|---|---|
| Description | Update business contact details and defaults |
| Actors | Approved seller (owner); admin with permission |
| Validation | Same field rules as application; GSTIN and PAN changes require re-review `Proposed` |
| Outcome | `200` |
| Failures | Sensitive field change while `SUSPENDED` → `409 SELLER_NOT_ACTIVE` |
| Business rules | Changing legal identity fields after approval puts the account into `PENDING_APPROVAL` again `Proposed` (PD-21 covers reinstatement behaviour) |

### F-SELLER-05 — Withdraw application

| Aspect | Detail |
|---|---|
| Description | Applicant withdraws a pending application |
| Actors | Applicant (owner) |
| Preconditions | Application status `PENDING_APPROVAL` |
| Outcome | `200` with application `WITHDRAWN`; seller status becomes `REJECTED`? — no, seller status returns to the pre-application state and is recorded as `WITHDRAWN` in application history |
| Failures | Application already decided → `409 APPLICATION_ALREADY_DECIDED` |
| Business rules | Withdrawal is recorded, never deleted |

### F-SELLER-06 — Admin review: approve

| Aspect | Detail |
|---|---|
| Description | An authorised admin approves an application |
| Actors | `ADMIN` / `SUPER_ADMIN` with `seller.approve` |
| Preconditions | Application `PENDING_APPROVAL`; required documents present; applicant not blocked |
| Main workflow | Validate prerequisites → set application `APPROVED`, seller `APPROVED`, `approved_at`, `approved_by` → history row → outbox `SELLER_APPROVED` → Auth grants `SELLER` asynchronously |
| Validation | Cannot approve own application; reviewer must not be the applicant |
| Outcome | `200` with seller status `APPROVED` |
| Failures | Already decided → `409 APPLICATION_ALREADY_DECIDED` (idempotent response if the same decision is repeated: `200` with current state); missing documents → `422 PREREQUISITES_NOT_MET`; self-approval → `403 SELF_APPROVAL_FORBIDDEN` |
| Business rules | Approval is the only path to the `SELLER` role. Repeated identical approval calls are idempotent and do not publish a second event |

### F-SELLER-07 — Admin review: reject

| Aspect | Detail |
|---|---|
| Description | Reject an application with a reason code and free-text note |
| Actors | `ADMIN` with `seller.approve` |
| Preconditions | Application `PENDING_APPROVAL` |
| Main workflow | Set application `REJECTED`, seller `REJECTED`, store `rejection_reason_code` and `rejection_reason` → history → outbox `SELLER_REJECTED` |
| Validation | Reason code from an allowlist (`DOCUMENTS_INVALID`, `BUSINESS_NOT_ELIGIBLE`, `DUPLICATE_ACCOUNT`, `POLICY_VIOLATION`, `OTHER`); free text 5–500 chars when code is `OTHER` |
| Outcome | `200` |
| Failures | Missing reason → `400 VALIDATION_ERROR` |
| Business rules | The reason is preserved for the applicant and for audit. Rejection does not delete the applicant's account |

### F-SELLER-08 — Suspend seller

| Aspect | Detail |
|---|---|
| Description | Suspend an approved seller, blocking new selling and new fulfilment actions by policy |
| Actors | `ADMIN` with `seller.approve` |
| Preconditions | Seller `APPROVED` |
| Main workflow | Set status `SUSPENDED`, record reason and actor → history → outbox `SELLER_SUSPENDED` → Auth revokes `SELLER`; Catalog deactivates products; Inventory and Order block new operations |
| Validation | Reason required; suspension of an already-suspended seller is idempotent |
| Outcome | `200` |
| Business rules | Existing confirmed orders remain processable to avoid penalising customers (PD-20). Reinstatement is a separate admin action |

### F-SELLER-09 — Reinstate seller

| Aspect | Detail |
|---|---|
| Description | Return a suspended seller to `APPROVED` |
| Actors | `ADMIN` with `seller.approve` |
| Preconditions | Seller `SUSPENDED` |
| Main workflow | Set `APPROVED` → history → outbox `SELLER_REINSTATED`; products require re-activation `Proposed` |
| Outcome | `200` |
| Failures | Seller not suspended → `409 INVALID_STATE_TRANSITION` |
| Business rules | Reinstatement does not automatically republish products; the seller (or admin) re-activates after review (PD-21) |

### F-SELLER-10 — Deactivate seller

| Aspect | Detail |
|---|---|
| Description | Permanently end a seller relationship |
| Actors | `SUPER_ADMIN`, or `ADMIN` with `seller.approve` |
| Preconditions | Seller `APPROVED` or `SUSPENDED` |
| Main workflow | Set `DEACTIVATED`, record reason → outbox `SELLER_DEACTIVATED`; open orders handled by policy |
| Outcome | `200` |
| Business rules | Deactivation is not deletion. Historical orders, commissions and settlements remain |

### F-SELLER-11 — Eligibility for other services

| Aspect | Detail |
|---|---|
| Description | Internal endpoints answering eligibility for one seller, by auth user, or in bulk |
| Actors | Auth, Catalog, Inventory, Order, Shipping |
| Preconditions | Allowlisted caller |
| Main workflow | Return `{ sellerId, status, eligible, fulfilmentType, reasons[] }` |
| Outcome | `200` |
| Failures | Unknown seller → `200` with `eligible: false, status: "NONE"` for by-user lookups; `404` for by-id lookups |
| Business rules | Eligible means status `APPROVED`. `PENDING_APPROVAL`, `REJECTED`, `SUSPENDED`, `DEACTIVATED` are all ineligible. Bulk lookup returns one entry per requested seller and never fails because one is unknown |

### F-SELLER-12 — Admin seller listing and history

| Aspect | Detail |
|---|---|
| Description | List sellers with filters and read the full status history and documents |
| Actors | `ADMIN`, `SUPER_ADMIN`, `SUPPORT` (read) |
| Main workflow | Paginated query by status, business name, applied date; detail returns documents and history |
| Outcome | `200` with pagination metadata |
| Business rules | `SUPPORT` may read but not decide |

## 3. Internal module structure

```text
src/main/java/com/slicko/seller/
├── SellerServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, StorageConfig, OpenApiConfig)
├── controller/
│   ├── SellerApplicationController.java
│   ├── SellerProfileController.java
│   ├── SellerDocumentController.java
│   ├── admin/SellerAdminController.java
│   ├── admin/SellerDecisionController.java
│   └── internal/SellerEligibilityController.java
├── dto/
│   ├── request/  (SubmitApplicationRequest, UpdateSellerRequest, DocumentRequest, DecisionRequest, SuspensionRequest)
│   └── response/ (SellerResponse, ApplicationResponse, DocumentResponse, EligibilityResponse, BulkEligibilityResponse)
├── entity/       (Seller, SellerApplication, SellerDocument, SellerStatusHistory)
├── enums/        (SellerStatus, ApplicationStatus, BusinessType, DocumentType, DocumentStatus, RejectionReasonCode)
├── exception/    (GlobalExceptionHandler, InvalidStateTransitionException, ErrorCode)
├── mapper/       (SellerMapper, ApplicationMapper, DocumentMapper)
├── repository/   (SellerRepository, SellerApplicationRepository, SellerDocumentRepository, SellerStatusHistoryRepository)
├── service/
│   ├── ApplicationService.java
│   ├── DocumentService.java
│   ├── SellerDecisionService.java
│   ├── SellerStatusPolicy.java
│   ├── EligibilityService.java
│   └── SellerQueryService.java
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/SellerEventPublisher.java
│   └── consumer/UserRegistrationListener.java
└── util/         (GstinValidator, PanValidator, StorageKeyPolicy)
```

## 4. Database design

Database: `seller_db`. Four domain tables plus standard technical tables.

### 4.1 `sellers`

One row per person or business that has ever applied, preserving identity across re-applications.

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public seller ID used everywhere |
| auth_user_id | UUID | — | — | No | — | `UNIQUE` | External reference to `auth_db.users.public_id` |
| business_name | VARCHAR(120) | — | — | No | — | — | Trading name |
| legal_name | VARCHAR(160) | — | — | Yes | NULL | — | Registered entity name |
| business_type | VARCHAR(30) | — | — | No | — | `CHECK (business_type IN ('INDIVIDUAL','PROPRIETORSHIP','PARTNERSHIP','PRIVATE_LIMITED','LLP','OTHER'))` | Entity type |
| contact_email | VARCHAR(320) | — | — | No | — | stored lower-case | Business contact |
| contact_phone | VARCHAR(20) | — | — | No | — | — | Business phone |
| support_email | VARCHAR(320) | — | — | Yes | NULL | — | Customer-facing support address |
| gstin | VARCHAR(15) | — | — | Yes | NULL | `CHECK (gstin IS NULL OR char_length(gstin) = 15)` | Tax registration |
| pan | VARCHAR(10) | — | — | Yes | NULL | `CHECK (pan IS NULL OR char_length(pan) = 10)` | Business PAN |
| address_line1 | VARCHAR(200) | — | — | Yes | NULL | — | Registered address |
| address_line2 | VARCHAR(200) | — | — | Yes | NULL | — | Registered address |
| city | VARCHAR(80) | — | — | Yes | NULL | — | City |
| state | VARCHAR(80) | — | — | Yes | NULL | — | State |
| postal_code | VARCHAR(10) | — | — | Yes | NULL | — | PIN code |
| country_code | CHAR(2) | — | — | No | `'IN'` | — | India only |
| status | VARCHAR(20) | — | — | No | `'PENDING_APPROVAL'` | `CHECK (status IN ('PENDING_APPROVAL','APPROVED','SUSPENDED','REJECTED','DEACTIVATED'))` | Current status |
| fulfilment_type | VARCHAR(20) | — | — | No | `'SELLER_FULFILLED'` | `CHECK (fulfilment_type IN ('SELLER_FULFILLED','PLATFORM_ARRANGED'))` | Default fulfilment policy for this seller (PD-15) |
| approved_at | TIMESTAMPTZ | — | — | Yes | NULL | — | First approval |
| approved_by | UUID | — | — | Yes | NULL | — | Admin public ID |
| suspended_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Latest suspension |
| suspension_reason_code | VARCHAR(40) | — | — | Yes | NULL | — | Coded reason |
| deactivated_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Deactivation |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Indexes: `uq_sellers_public_id`, `uq_sellers_auth_user (auth_user_id)`, `ix_sellers_status (status, created_at DESC)`, `ix_sellers_business_name_trgm (business_name gin_trgm_ops)` `Proposed`.

### 4.2 `seller_applications`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public application ID |
| seller_id | BIGINT | — | `sellers.id` | No | — | `ON DELETE CASCADE` | Applicant |
| applicant_auth_user_id | UUID | — | — | No | — | — | Submitted-by identity (audit) |
| business_name | VARCHAR(120) | — | — | No | — | — | Snapshot at submission |
| business_type | VARCHAR(30) | — | — | No | — | Same check as `sellers` | Snapshot |
| gstin | VARCHAR(15) | — | — | Yes | NULL | — | Snapshot |
| pan | VARCHAR(10) | — | — | Yes | NULL | — | Snapshot |
| annual_turnover_paise | BIGINT | — | — | Yes | NULL | `CHECK (annual_turnover_paise IS NULL OR annual_turnover_paise >= 0)` | Declared turnover |
| category_focus | VARCHAR(200) | — | — | Yes | NULL | — | Free-text description of planned catalogue |
| status | VARCHAR(20) | — | — | No | `'PENDING_APPROVAL'` | `CHECK (status IN ('PENDING_APPROVAL','APPROVED','REJECTED','WITHDRAWN'))` | Application state |
| submitted_at | TIMESTAMPTZ | — | — | No | `now()` | — | Submission |
| reviewed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Decision time |
| reviewed_by | UUID | — | — | Yes | NULL | — | Reviewer |
| rejection_reason_code | VARCHAR(40) | — | — | Yes | NULL | `CHECK (... IN ('DOCUMENTS_INVALID','BUSINESS_NOT_ELIGIBLE','DUPLICATE_ACCOUNT','POLICY_VIOLATION','OTHER'))` | Coded reason |
| rejection_reason | VARCHAR(500) | — | — | Yes | NULL | — | Human-readable reason |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Indexes: `ix_seller_applications_seller (seller_id, submitted_at DESC)`, partial unique `uq_seller_applications_one_pending UNIQUE (seller_id) WHERE status = 'PENDING_APPROVAL'`.

### 4.3 `seller_documents`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public document ID |
| seller_id | BIGINT | — | `sellers.id` | No | — | `ON DELETE CASCADE` | Owner |
| application_id | BIGINT | — | `seller_applications.id` | Yes | NULL | `ON DELETE SET NULL` | Application it supports |
| document_type | VARCHAR(30) | — | — | No | — | `CHECK (document_type IN ('GST_CERTIFICATE','PAN_CARD','BANK_PROOF','ADDRESS_PROOF','OTHER'))` | Kind |
| storage_key | VARCHAR(512) | — | — | No | — | — | Object-storage key |
| file_name | VARCHAR(200) | — | — | No | — | — | Original name |
| content_type | VARCHAR(100) | — | — | No | — | `CHECK (content_type IN ('application/pdf','image/jpeg','image/png'))` | MIME |
| size_bytes | BIGINT | — | — | No | — | `CHECK (size_bytes > 0 AND size_bytes <= 10485760)` | Max 10 MB |
| status | VARCHAR(16) | — | — | No | `'PENDING'` | `CHECK (status IN ('PENDING','VERIFIED','REJECTED'))` | Review state |
| reviewed_by | UUID | — | — | Yes | NULL | — | Reviewer |
| reviewed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Review time |
| rejection_reason | VARCHAR(300) | — | — | Yes | NULL | — | Why rejected |
| uploaded_at | TIMESTAMPTZ | — | — | No | `now()` | — | Upload time |

Indexes: `ix_seller_documents_seller (seller_id, status)`, `ix_seller_documents_application (application_id)`.

### 4.4 `seller_status_history`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| seller_id | BIGINT | — | `sellers.id` | No | — | `ON DELETE CASCADE` | Subject |
| from_status | VARCHAR(20) | — | — | Yes | NULL | — | NULL for the first row |
| to_status | VARCHAR(20) | — | — | No | — | — | New status |
| reason_code | VARCHAR(40) | — | — | Yes | NULL | — | Coded reason |
| reason | VARCHAR(500) | — | — | Yes | NULL | — | Free text |
| actor_auth_user_id | UUID | — | — | Yes | NULL | — | NULL for system |
| actor_role | VARCHAR(20) | — | — | Yes | NULL | — | Role at the time |
| correlation_id | VARCHAR(64) | — | — | Yes | NULL | — | Trace link |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | Transition time |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Row creation |

Index: `ix_seller_status_history_seller (seller_id, occurred_at DESC)`.

### 4.5 Business validations

1. One seller row per `auth_user_id`.
2. At most one `PENDING_APPROVAL` application per seller.
3. Only an `APPROVED` seller is eligible to sell.
4. Status transitions follow the model in §10; invalid transitions are rejected by the service layer.
5. A reviewer may not be the applicant.
6. Documents are never physically deleted; rejected documents remain for audit.

## 5. Entity relationship diagram

```mermaid
erDiagram
    SELLERS ||--o{ SELLER_APPLICATIONS : "submits"
    SELLERS ||--o{ SELLER_DOCUMENTS : "provides"
    SELLER_APPLICATIONS ||--o{ SELLER_DOCUMENTS : "supports"
    SELLERS ||--o{ SELLER_STATUS_HISTORY : "records"

    SELLERS {
        bigint id PK
        uuid public_id UK
        uuid auth_user_id UK
        varchar business_name
        varchar status
        varchar fulfilment_type
        timestamptz approved_at
    }
    SELLER_APPLICATIONS {
        bigint id PK
        uuid public_id UK
        bigint seller_id FK
        varchar status
        varchar rejection_reason_code
    }
    SELLER_DOCUMENTS {
        bigint id PK
        uuid public_id UK
        bigint seller_id FK
        bigint application_id FK
        varchar document_type
        varchar status
    }
    SELLER_STATUS_HISTORY {
        bigint id PK
        bigint seller_id FK
        varchar from_status
        varchar to_status
        uuid actor_auth_user_id
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **21** (7 seller-facing, 9 admin, 1 document review, 3 internal, 1 signed-URL).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | POST | `/sellers/apply` | Submit application | Yes | Authenticated non-seller |
| 2 | GET | `/sellers/me` | Own seller profile and status | Yes | Owner |
| 3 | PUT | `/sellers/me` | Update business details | Yes | Owner |
| 4 | POST | `/sellers/me/documents` | Register a document | Yes | Owner |
| 5 | GET | `/sellers/me/documents` | List own documents | Yes | Owner |
| 6 | DELETE | `/sellers/me/documents/{documentId}` | Remove an unreviewed document | Yes | Owner |
| 7 | POST | `/sellers/me/application/withdraw` | Withdraw pending application | Yes | Owner |
| 8 | GET | `/admin/sellers` | List sellers with filters | Yes | `seller.review` |
| 9 | GET | `/admin/sellers/{sellerId}` | Seller detail | Yes | `seller.review` |
| 10 | GET | `/admin/sellers/{sellerId}/history` | Status history | Yes | `seller.review` |
| 11 | GET | `/admin/sellers/{sellerId}/documents` | Document list | Yes | `seller.review` |
| 12 | GET | `/admin/sellers/{sellerId}/documents/{documentId}/url` | Signed document URL | Yes | `seller.review` |
| 13 | PUT | `/admin/sellers/{sellerId}/documents/{documentId}/review` | Verify or reject a document | Yes | `seller.approve` |
| 14 | POST | `/admin/sellers/{sellerId}/approve` | Approve seller | Yes | `seller.approve` |
| 15 | POST | `/admin/sellers/{sellerId}/reject` | Reject application | Yes | `seller.approve` |
| 16 | POST | `/admin/sellers/{sellerId}/suspend` | Suspend seller | Yes | `seller.approve` |
| 17 | POST | `/admin/sellers/{sellerId}/reinstate` | Reinstate seller | Yes | `seller.approve` |
| 18 | POST | `/admin/sellers/{sellerId}/deactivate` | Deactivate seller | Yes | `seller.approve` |
| 19 | GET | `/internal/v1/sellers/{sellerId}/eligibility` | Eligibility by seller ID | Yes | Service allowlist |
| 20 | GET | `/internal/v1/sellers/by-user/{authUserId}/eligibility` | Eligibility by auth user | Yes | Service allowlist |
| 21 | POST | `/internal/v1/sellers/eligibility/bulk` | Bulk eligibility | Yes | Service allowlist |

### 6.2 Submit application

`POST /api/v1/sellers/apply`

```json
{
  "businessName": "Priya Handlooms",
  "legalName": "Priya Handlooms Private Limited",
  "businessType": "PRIVATE_LIMITED",
  "contactEmail": "seller@priyahandlooms.example",
  "contactPhone": "+919876500011",
  "supportEmail": "help@priyahandlooms.example",
  "gstin": "29ABCDE1234F1Z5",
  "pan": "ABCDE1234F",
  "address": {
    "line1": "18, Weaver Street",
    "line2": "Jayanagar 4th Block",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560011",
    "countryCode": "IN"
  },
  "annualTurnoverPaise": 450000000,
  "categoryFocus": "Handloom sarees and fabrics",
  "documents": [
    {
      "documentType": "GST_CERTIFICATE",
      "storageKey": "seller-docs/2026/12/gst-abc.pdf",
      "fileName": "gst-certificate.pdf",
      "contentType": "application/pdf",
      "sizeBytes": 284112
    }
  ]
}
```

`201 Created`

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "applicationId": "e91b7d20-4c33-4a88-8f10-6b2c9d8e7f01",
    "status": "PENDING_APPROVAL",
    "submittedAt": "2026-12-08T09:30:00Z",
    "documents": [
      { "documentId": "3a7c...", "documentType": "GST_CERTIFICATE", "status": "PENDING" }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

Errors: `409 APPLICATION_ALREADY_PENDING`, `409 ALREADY_A_SELLER`, `422 REQUIRED_DOCUMENT_MISSING`, `400 VALIDATION_ERROR`.

### 6.3 Approve

`POST /api/v1/admin/sellers/{sellerId}/approve`

```json
{ "note": "Documents verified; catalogue plan acceptable" }
```

`200 OK`

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "status": "APPROVED",
    "approvedAt": "2026-12-08T11:00:00Z",
    "approvedBy": "0d5f...admin-public-id"
  },
  "meta": { "correlationId": "..." }
}
```

Errors: `403 SELF_APPROVAL_FORBIDDEN`, `409 INVALID_STATE_TRANSITION`, `422 PREREQUISITES_NOT_MET`, `404 SELLER_NOT_FOUND`.

### 6.4 Reject

```json
{
  "reasonCode": "DOCUMENTS_INVALID",
  "reason": "GST certificate is illegible; please upload a clear scan."
}
```

`200 OK` with status `REJECTED`. The reason is visible to the applicant through `GET /sellers/me`.

### 6.5 Suspend and reinstate

Suspend body:

```json
{
  "reasonCode": "POLICY_VIOLATION",
  "reason": "Repeated dispatch of expired stock",
  "blockFulfilment": false
}
```

`200 OK` with status `SUSPENDED`. `blockFulfilment` defaults to `false` so already-confirmed customer orders can still ship (PD-20).

### 6.6 Eligibility

`GET /internal/v1/sellers/{sellerId}/eligibility`

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "status": "APPROVED",
    "eligible": true,
    "fulfilmentType": "SELLER_FULFILLED",
    "reasons": []
  }
}
```

Bulk request:

```json
{ "sellerIds": ["7b3e...", "c14a..."] }
```

Bulk response returns one entry per requested ID, including `status: "NONE"` and `eligible: false` for unknown IDs. A bulk call never fails on unknown data; it fails only on malformed input.

### 6.7 Pagination and filters

`GET /api/v1/admin/sellers?status=PENDING_APPROVAL&query=handloom&page=0&size=20&sort=createdAt,desc`

Allowed sort fields: `createdAt`, `businessName`, `status`, `approvedAt`. Maximum size 100.

## 7. Kafka events

### 7.1 Produced

Topic `slicko.seller.seller.v1`, key = seller `public_id`.

| Event | Trigger | Payload |
|---|---|---|
| `SELLER_APPLICATION_SUBMITTED` | Application created | `sellerId, applicationId, authUserId, businessName, businessType, submittedAt` |
| `SELLER_APPROVED` | Approval committed | `sellerId, authUserId, businessName, fulfilmentType, approvedAt, approvedBy` |
| `SELLER_REJECTED` | Rejection committed | `sellerId, authUserId, reasonCode, reason, rejectedAt` |
| `SELLER_SUSPENDED` | Suspension committed | `sellerId, authUserId, reasonCode, reason, suspendedAt, blockFulfilment` |
| `SELLER_REINSTATED` | Reinstatement committed | `sellerId, authUserId, reinstatedAt` |
| `SELLER_DEACTIVATED` | Deactivation committed | `sellerId, authUserId, reason, deactivatedAt` |

Consumers: Auth (role projection), Catalog (product activation/visibility), Inventory (block new stock actions), Order (checkout eligibility, fulfilment policy), Notification (applicant/seller email), Admin dashboards.

Event example:

```json
{
  "eventId": "0c9d8e71-2a4b-4f6e-8d13-7b5c4a3e2f10",
  "eventType": "SELLER_APPROVED",
  "aggregateId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "occurredAt": "2026-12-08T11:00:00Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "authUserId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "businessName": "Priya Handlooms",
    "fulfilmentType": "SELLER_FULFILLED",
    "approvedAt": "2026-12-08T11:00:00Z",
    "approvedBy": "0d5f..."
  }
}
```

### 7.2 Consumed

Topic `slicko.auth.user.v1`, group `seller-service`.

| Event | Effect |
|---|---|
| `USER_REGISTERED` | Nothing is created automatically; the event is recorded and used to validate that an applicant has a real identity `Proposed` |

Failure handling: retry with backoff, then DLT. Events that cannot be published remain `PENDING` in the outbox and are retried; the business transaction is already committed.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Auth | `POST /internal/v1/auth/users/{id}/roles/revoke` | Immediate seller revocation on suspension | Retried; `SELLER_SUSPENDED` is the reliable path |
| Outbound | Notification | Events | Applicant and seller emails | Not blocking |
| Inbound | Auth | `GET .../by-user/{authUserId}/eligibility` | Login-time seller status | Returns `NONE` on error so login still works |
| Inbound | Catalog | `GET .../{sellerId}/eligibility` | Before product create/activate | Catalog rejects the write |
| Inbound | Order | Bulk eligibility | Checkout validation | Checkout aborts |
| Inbound | Inventory, Shipping | Eligibility | Gate stock and fulfilment actions | Operation rejected |

## 9. Security

| Concern | Rule |
|---|---|
| Seller identity | Always resolved from `auth_user_id` in the token; a `sellerId` in a payload is never trusted for ownership |
| Ownership | Seller endpoints operate on the caller's own seller row only |
| Admin decisions | Require `seller.approve`; `SUPPORT` cannot decide |
| Self-approval | The reviewer's public ID must differ from the applicant's `auth_user_id` |
| Documents | Served only through short-lived signed URLs to callers with `seller.review`; keys never exposed to the seller's own API consumers |
| Personal data | KYC data is restricted; logs contain only IDs and statuses |
| Audit | Every decision writes `seller_status_history` with actor, role and reason |
| Internal endpoints | `X-Caller-Service` allowlist plus JWT validation |

## 10. Business workflows and state transitions

### 10.1 Seller status model

```mermaid
stateDiagram-v2
    [*] --> PENDING_APPROVAL: apply
    PENDING_APPROVAL --> APPROVED: admin approves
    PENDING_APPROVAL --> REJECTED: admin rejects
    PENDING_APPROVAL --> REJECTED: applicant withdraws
    REJECTED --> PENDING_APPROVAL: reapply
    APPROVED --> SUSPENDED: admin suspends
    SUSPENDED --> APPROVED: admin reinstates
    APPROVED --> DEACTIVATED: admin deactivates
    SUSPENDED --> DEACTIVATED: admin deactivates
```

Application status model:

| From | To | Trigger |
|---|---|---|
| — | `PENDING_APPROVAL` | Submit |
| `PENDING_APPROVAL` | `APPROVED` | Approve |
| `PENDING_APPROVAL` | `REJECTED` | Reject |
| `PENDING_APPROVAL` | `WITHDRAWN` | Applicant withdraws |

### 10.2 Application and approval

```mermaid
sequenceDiagram
    autonumber
    participant U as Applicant
    participant S as Seller Service
    participant D as seller_db
    participant K as Kafka
    participant A as Admin
    U->>S: POST /sellers/apply
    S->>D: insert sellers (PENDING_APPROVAL) + application + documents
    S->>D: outbox SELLER_APPLICATION_SUBMITTED
    S-->>U: 201
    S->>K: publish event
    A->>S: POST /admin/sellers/{id}/approve
    S->>S: verify reviewer != applicant, documents present
    S->>D: status APPROVED + history + outbox SELLER_APPROVED
    S-->>A: 200
    S->>K: publish SELLER_APPROVED
    K->>A2: Auth grants SELLER role
```

### 10.3 Suspension propagation

```mermaid
flowchart TD
    A["Admin suspends seller"] --> B["sellers.status = SUSPENDED + history"]
    B --> C["outbox SELLER_SUSPENDED"]
    C --> D["Auth revokes SELLER role"]
    C --> E["Catalog deactivates products"]
    C --> F["Inventory blocks new stock actions"]
    C --> F2["Order excludes seller at checkout"]
    C --> G["Notification emails seller"]
    D --> H["Seller portal shows suspended state"]
```

### 10.4 Failure handling and compensation

| Failure | Behaviour |
|---|---|
| Approval committed but Auth role grant fails | Event retried; until it succeeds the seller sees `APPROVED` but seller endpoints still enforce eligibility, so no unauthorised selling occurs |
| Product deactivation fails after suspension | Catalog's own event consumer retries; Order also checks eligibility at checkout, so a lingering active product cannot be sold |
| Document storage upload fails | Metadata cannot be registered without a valid key; the client retries upload |
| Duplicate approval click | Second call is idempotent: no new event, `200` with current state |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | GSTIN/PAN validation; reason-code rules; status transition table; eligibility mapping |
| Service | Apply → approve → suspend → reinstate; reject with reason preserved; withdraw; re-apply after rejection; concurrent approve/reject |
| Controller | All 21 endpoints; `SUPPORT` cannot decide; self-approval blocked; pagination and sort allowlist |
| Repository | Unique `auth_user_id`; one pending application; status history ordering |
| Integration | Flyway from empty; outbox row written in the same transaction as the status change |
| Kafka | `SELLER_APPROVED` consumed once; duplicate suspension produces one revocation; DLT on malformed payload |
| Security | Seller A cannot read or edit seller B; document URL requires permission; internal endpoint rejects unknown callers |
| Negative | Approve without documents; suspend an unapproved seller; reinstate an approved seller; deactivate twice |
