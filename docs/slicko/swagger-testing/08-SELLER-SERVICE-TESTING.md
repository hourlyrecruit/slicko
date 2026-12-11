# 08 — Seller Service Testing

## Service overview

The seller service owns seller applications, documents, seller profiles and admin decisions.
Approval grants the `SELLER` role (through the auth internal grant) and makes the seller
eligible for checkout. Only `APPROVED` sellers can sell.

- **Port:** 8083. **Base URL (direct):** `http://localhost:8083`
- **Swagger UI:** `http://localhost:8083/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8083/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/sellers/**`, `/api/v1/admin/sellers/**`)

## Dependencies

- Postgres (seller database): `sellers`, `seller_applications`, `seller_documents`, `seller_status_history`, `processed_events`, `outbox_events`. Migrations: `V1__init.sql`, `V2__country_code_varchar.sql`.
- Auth service: internal role grant on approval; identity lookup for eligibility.
- S3 (or S3-compatible storage) for document signed URLs. Document create is metadata only.

## Authentication requirements

- Apply / my profile / my documents: authenticated user (becomes seller after approval).
- Admin list/detail/history/documents: `seller.review` or `seller.approve`.
- Approve/reject/suspend/reinstate/deactivate and document review: `seller.approve`.

## Roles and permissions

Seller statuses (`SellerStatus`): `PENDING_APPROVAL`, `APPROVED`, `SUSPENDED`, `REJECTED`.
Application statuses (`ApplicationStatus`): `PENDING_APPROVAL`, `APPROVED`, `REJECTED`.
Business types: `INDIVIDUAL`, `PROPRIETORSHIP`, `PARTNERSHIP`, `PRIVATE_LIMITED`, `LLP`.
Fulfilment type in code: `SELLER_FULFILLED` only.
Document types: `GST_CERTIFICATE`, `PAN_CARD`, `BANK_PROOF`, `ADDRESS_PROOF`. Document statuses: `PENDING`, `VERIFIED`.
Rejection reason codes: `DOCUMENTS_INVALID`, `BUSINESS_NOT_ELIGIBLE`, `DUPLICATE_ACCOUNT`, `POLICY_VIOLATION`.

## Test accounts needed

Seller applicant (any registered user), Admin with `seller.approve`, second applicant for reject tests.

## Required test data

- Business details + one document metadata row per application (see DocumentRequest below).
- `storageKey` values are fake local keys, for example `sellers/test/gst.pdf`. No real file upload exists.

---

## SELLER-API-001 — Submit seller application

- **Method / endpoint:** `POST /api/v1/sellers/apply`
- **Role / permission:** Authenticated (any user).
- **Headers:** `Authorization: Bearer <applicant-token>`, `Content-Type: application/json`
- **Request body** (`SubmitApplicationRequest`): businessName 2–120 required; legalName max 160; businessType required; contactEmail `@Email` required; contactPhone pattern `^\+?[0-9]{8,15}$` required; supportEmail optional email; gstin, pan optional strings; address optional (`AddressRequest`); annualTurnoverPaise `@PositiveOrZero`; categoryFocus max 200; documents optional list of `DocumentRequest` (documentType required, storageKey max 512, fileName max 200, contentType max 100, sizeBytes positive).

```json
{
  "businessName": "Asha Stores",
  "legalName": "Asha Stores Pvt Ltd",
  "businessType": "PRIVATE_LIMITED",
  "contactEmail": "seller.shop@test.local",
  "contactPhone": "+919876543210",
  "gstin": "27ABCDE1234F1Z5",
  "address": { "line1": "1 Market Street", "city": "Pune", "state": "Maharashtra", "postalCode": "411001", "countryCode": "IN" },
  "documents": [
    { "documentType": "GST_CERTIFICATE", "storageKey": "sellers/test/gst.pdf", "fileName": "gst.pdf", "contentType": "application/pdf", "sizeBytes": 10240 }
  ]
}
```

- **Preconditions:** Applicant registered and logged in; no pending application (or record duplicate behavior).
- **Expected status:** 201 (record actual).
- **Expected response** (`SubmitApplicationResponse`): `sellerId`, `applicationId`, `status` = `PENDING_APPROVAL`, `submittedAt`, `documents[]`.
- **Database verification:** rows in `sellers` (status PENDING_APPROVAL), `seller_applications`, `seller_documents`.
- **Business outcome:** Seller exists but is **not** eligible to sell until approval.

Negative: contactPhone with letters → 422. postalCode not 6-digit PIN (`^[1-9][0-9]{5}$`) → 422. countryCode not 2 letters → 422. Missing businessName → 422. No token → 401.
Duplicate: submitting again while pending → 409 or new application (record actual `code`).

## SELLER-API-002 — Withdraw my application

- **Method / endpoint:** `POST /api/v1/sellers/me/application/withdraw`
- **Role / permission:** Authenticated applicant/seller.
- **Headers:** `Authorization: Bearer <applicant-token>`, `Content-Type: application/json`
- **Request body:** empty or `{}` per Swagger schema.
- **Preconditions:** SELLER-API-001 done with a second test account (keep the main seller pending for approval tests).
- **Expected status:** 200.
- **Expected response:** application/seller status reflects withdrawal (record actual status value).
- **Database verification:** `seller_applications`/`sellers` status changed; `seller_status_history` row added.
- **Business outcome:** Applicant exits the queue. Seller remains ineligible.

## SELLER-API-003 — My seller profile (get)

- **Method / endpoint:** `GET /api/v1/sellers/me`
- **Role / permission:** Authenticated seller/applicant.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Preconditions:** SELLER-API-001 done.
- **Expected status:** 200.
- **Expected response** (`SellerResponse`): `sellerId`, `authUserId`, `businessName`, `legalName`, `businessType`, `contactEmail`, `contactPhone`, `supportEmail`, `gstin`, `pan`, `address`, `approvedAt`, `approvedBy`, `suspendedAt`, `suspensionReasonCode`, `deactivatedAt`, `createdAt`, `updatedAt`, `latestApplication`, `documents[]`.
- **Business outcome:** Seller sees own profile and application state. Use `sellerId` in later tests.

Negative: customer with no seller record → 404 (record actual). No token → 401.

## SELLER-API-004 — Update my seller profile

- **Method / endpoint:** `PUT /api/v1/sellers/me`
- **Role / permission:** Authenticated seller.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`UpdateSellerRequest`): businessName 2–120 and contactEmail/contactPhone required (same rules as apply); legalName, supportEmail, gstin, pan, address optional:

```json
{
  "businessName": "Asha Stores 2",
  "contactEmail": "seller.shop@test.local",
  "contactPhone": "+919876543210",
  "address": { "line1": "2 Market Street", "city": "Pune", "state": "Maharashtra", "postalCode": "411002", "countryCode": "IN" }
}
```

- **Expected status:** 200 with updated `SellerResponse`.
- **Database verification:** `sellers` row updated; status unchanged (PUT does not change approval state).
- **Business outcome:** Profile corrections saved.

Negative: short businessName → 422. Bad phone → 422.

## SELLER-API-005 — Add my document

- **Method / endpoint:** `POST /api/v1/sellers/me/documents`
- **Role / permission:** Authenticated seller/applicant.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`DocumentRequest`):

```json
{ "documentType": "PAN_CARD", "storageKey": "sellers/test/pan.pdf", "fileName": "pan.pdf", "contentType": "application/pdf", "sizeBytes": 8192 }
```

- **Expected status:** 201 (record actual).
- **Expected response** (`DocumentResponse`): `documentId`, `documentType`, `fileName`, `contentType`, `sizeBytes`, `status` = `PENDING`, `uploadedAt`, `reviewedAt` null, rawjectionReason null.
- **Database verification:** `seller_documents` row with status PENDING.
- **Business outcome:** Document queued for admin review. No file bytes are uploaded by this API.

Negative: sizeBytes 0 → 422. Unknown documentType → 422. Missing storageKey → 422.

## SELLER-API-006 — List my documents

- **Method / endpoint:** `GET /api/v1/sellers/me/documents`
- **Role / permission:** Authenticated seller.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; list includes documents from SELLER-API-001/005 in `PENDING` (or reviewed status).
- **Business outcome:** Seller tracks document state.

## SELLER-API-007 — Delete my document

- **Method / endpoint:** `DELETE /api/v1/sellers/me/documents/{documentId}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `documentId` (UUID).
- **Preconditions:** A deletable PENDING document exists (use the one from SELLER-API-005).
- **Expected status:** 200 or 204 (record actual). Follow-up list no longer shows it.
- **Database verification:** `seller_documents` row removed or marked deleted (check actual schema behavior).

Negative: deleting a VERIFIED document may be rejected (record actual). Other seller's document → 403/404.

## SELLER-API-008 — Admin list sellers

- **Method / endpoint:** `GET /api/v1/admin/sellers`
- **Role / permission:** `seller.review` or `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** status/search/pagination per Swagger schema.
- **Preconditions:** At least one application submitted.
- **Expected status:** 200; the pending seller appears. Response items are seller summaries (check schema for exact fields).
- **Database verification:** count matches `sellers` rows for the filter.
- **Business outcome:** Admin review queue works.

Authorization: CUSTOMER → 403. Seller token → 403.

## SELLER-API-009 — Admin seller detail

- **Method / endpoint:** `GET /api/v1/admin/sellers/{sellerId}`
- **Role / permission:** `seller.review` or `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Path variables:** `sellerId`.
- **Expected status:** 200, full `SellerResponse` including `latestApplication` and `documents[]`.
- **Business outcome:** Admin sees everything needed for a decision.

Negative: unknown UUID → 404.

## SELLER-API-010 — Admin documents list

- **Method / endpoint:** `GET /api/v1/admin/sellers/{sellerId}/documents`
- **Role / permission:** `seller.review` or `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200; documents of that seller with statuses.
- **Business outcome:** Admin reviews papers before approval.

## SELLER-API-011 — Admin document signed URL

- **Method / endpoint:** `GET /api/v1/admin/sellers/{sellerId}/documents/{documentId}/url`
- **Role / permission:** `seller.review` or `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200 with `SignedUrlResponse` (`documentId`, `url`, `expiresAt`) when storage is configured. Without S3 config locally this may return an error — record actual status; do not mark PASS on an error body.
- **Business outcome:** Admin can open the stored file through a short-lived URL.

## SELLER-API-012 — Review a document (admin)

- **Method / endpoint:** `PUT /api/v1/admin/sellers/{sellerId}/documents/{documentId}/review`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`DocumentReviewRequest`: status `PENDING`/`VERIFIED`, rejectionReason max 300):

```json
{ "status": "VERIFIED" }
```

- **Preconditions:** Document exists in PENDING.
- **Expected status:** 200; document status `VERIFIED`.
- **Database verification:** `seller_documents.status` updated; `reviewedAt` set.
- **Business outcome:** Document cleared for approval.

Negative: CUSTOMER/SELLER token → 403. Unknown document → 404.

## SELLER-API-013 — Approve seller (admin)

- **Method / endpoint:** `POST /api/v1/admin/sellers/{sellerId}/approve`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`DecisionRequest`: note max 500, optional):

```json
{ "note": "Documents verified" }
```

- **Preconditions:** Seller in PENDING_APPROVAL (SELLER-API-001).
- **Steps:** Approve. Then log in as the seller and call `GET /api/v1/auth/me`. Then call SELLER-API-003.
- **Expected status:** 200.
- **Expected response** (`SellerStatusChangeResponse`): `sellerId`, `status` = `APPROVED`, `approvedAt`, `approvedBy`, `changedAt`.
- **Database verification:** `sellers.status` = APPROVED; `seller_status_history` row; auth `user_roles` now contains SELLER (check via `/me` roles).
- **Business outcome:** Seller is eligible to sell. This unblocks catalog product creation and checkout.

Negative: approving an already APPROVED seller → 409 (record actual). CUSTOMER token → 403.

## SELLER-API-014 — Reject seller (admin)

- **Method / endpoint:** `POST /api/v1/admin/sellers/{sellerId}/reject`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`RejectRequest`: reasonCode required enum, reason max 500 optional):

```json
{ "reasonCode": "DOCUMENTS_INVALID", "reason": "GST certificate unclear" }
```

- **Preconditions:** A second applicant in PENDING_APPROVAL.
- **Expected status:** 200; status `REJECTED`; `latestApplication.rejectionReasonCode` set.
- **Database verification:** `sellers` + `seller_applications` + history rows updated.
- **Business outcome:** Applicant told why; seller stays ineligible. Checkout with this sellerId must fail (covered in order tests).

## SELLER-API-015 — Suspend seller (admin)

- **Method / endpoint:** `POST /api/v1/admin/sellers/{sellerId}/suspend`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`SuspendRequest`: reasonCode max 40 optional, reason required max 500, blockFulfilment optional boolean):

```json
{ "reason": "Policy violation under review", "blockFulfilment": true }
```

- **Preconditions:** Seller APPROVED.
- **Expected status:** 200; status `SUSPENDED`.
- **Database verification:** `suspendedAt` + reason code set; history row added.
- **Business outcome:** Seller becomes ineligible; new checkouts with this seller fail. Reinstate to undo (SELLER-API-016).

## SELLER-API-016 — Reinstate seller (admin)

- **Method / endpoint:** `POST /api/v1/admin/sellers/{sellerId}/reinstate`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** `DecisionRequest` (`{"note": "..."}`) or empty per schema.
- **Preconditions:** Seller SUSPENDED.
- **Expected status:** 200; status back to `APPROVED` (record actual).
- **Business outcome:** Seller eligible again.

## SELLER-API-017 — Deactivate seller (admin)

- **Method / endpoint:** `POST /api/v1/admin/sellers/{sellerId}/deactivate`
- **Role / permission:** `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`DeactivateRequest`: reason required max 500):

```json
{ "reason": "Seller closed business" }
```

- **Preconditions:** Use a throwaway approved seller, not the main test seller.
- **Expected status:** 200; `deactivatedAt` set.
- **Business outcome:** Seller permanently out (record whether re-approval is possible; code decides).

## SELLER-API-018 — Seller status history (admin)

- **Method / endpoint:** `GET /api/v1/admin/sellers/{sellerId}/history`
- **Role / permission:** `seller.review` or `seller.approve`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200; list of `StatusHistoryResponse` (`fromStatus`, `toStatus`, `reasonCode`, `reason`, `actorAuthUserId`, `actorRole`, `correlationId`, `occurredAt`) covering every transition you performed.
- **Business outcome:** Audit trail complete.

## Internal endpoints (not customer APIs)

- `GET /internal/v1/sellers/{sellerId}/eligibility`
- `GET /internal/v1/sellers/by-user/{authUserId}/eligibility`
- `POST /internal/v1/sellers/eligibility/bulk` (`BulkEligibilityRequest`: sellerIds max 200)

These need `X-Internal-Service-Token` + `X-Caller-Service`. Negative test with a customer JWT only → 401.

## Known limitations

- Document upload is metadata only; there is no multipart file upload endpoint (**NOT IMPLEMENTED** as file transfer).
- `FulfilmentType` has only `SELLER_FULFILLED`; platform fulfilment is not implemented (**PENDING**).
- No public seller directory endpoint for customers (**NOT IMPLEMENTED**).
- Signed URL endpoint needs storage config; on a bare local stack it may error (see SELLER-API-011).
