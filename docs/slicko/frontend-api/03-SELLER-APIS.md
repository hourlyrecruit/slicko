# 03 – Seller APIs (`slicko-seller`)

Gateway routes:

- `Path=/api/v1/sellers/**` → `lb://slicko-seller`
- `Path=/api/v1/admin/sellers/**` → `lb://slicko-seller`

The gateway requires role `SELLER` for `/api/v1/seller/**` (product paths), but **not** for
`/api/v1/sellers/**` (this service). Any authenticated user may apply or read their own profile.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | POST | `/api/v1/sellers/apply` | Bearer | Submit application → 201 |
| 2 | POST | `/api/v1/sellers/me/application/withdraw` | Bearer | Withdraw pending |
| 3 | GET | `/api/v1/sellers/me` | Bearer | Own seller profile |
| 4 | PUT | `/api/v1/sellers/me` | Bearer | Update own profile |
| 5 | POST | `/api/v1/sellers/me/documents` | Bearer | Add document metadata → 201 |
| 6 | GET | `/api/v1/sellers/me/documents` | Bearer | List own documents |
| 7 | DELETE | `/api/v1/sellers/me/documents/{documentId}` | Bearer | Remove → 204 |
| 8 | GET | `/api/v1/admin/sellers` | Bearer | `seller.review` or `seller.approve` |
| 9 | GET | `/api/v1/admin/sellers/{sellerId}` | Bearer | `seller.review` or `seller.approve` |
| 10 | GET | `/api/v1/admin/sellers/{sellerId}/history` | Bearer | `seller.review` or `seller.approve` |
| 11 | GET | `/api/v1/admin/sellers/{sellerId}/documents` | Bearer | `seller.review` or `seller.approve` |
| 12 | GET | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/url` | Bearer | Signed URL |
| 13 | PUT | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/review` | Bearer | `seller.approve` |
| 14 | POST | `/api/v1/admin/sellers/{sellerId}/approve` | Bearer | `seller.approve` |
| 15 | POST | `/api/v1/admin/sellers/{sellerId}/reject` | Bearer | `seller.approve` |
| 16 | POST | `/api/v1/admin/sellers/{sellerId}/suspend` | Bearer | `seller.approve` |
| 17 | POST | `/api/v1/admin/sellers/{sellerId}/reinstate` | Bearer | `seller.approve` |
| 18 | POST | `/api/v1/admin/sellers/{sellerId}/deactivate` | Bearer | `seller.approve` |

All responses use the shared envelope unless marked otherwise.

---

## 1. Apply

```json
{
  "businessName": "Priya Textiles",
  "legalName": "Priya Textiles Pvt Ltd",
  "businessType": "PRIVATE_LIMITED",
  "contactEmail": "seller@priyatextiles.in",
  "contactPhone": "+919876543210",
  "supportEmail": "support@priyatextiles.in",
  "gstin": "29ABCDE1234F1Z5",
  "pan": "ABCDE1234F",
  "address": {
    "line1": "12 MG Road",
    "line2": "Unit 4",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560001",
    "countryCode": "IN"
  },
  "annualTurnoverPaise": 250000000,
  "categoryFocus": "Apparel",
  "documents": [
    {
      "documentType": "GST_CERTIFICATE",
      "storageKey": "seller-docs/gst.pdf",
      "fileName": "gst.pdf",
      "contentType": "application/pdf",
      "sizeBytes": 48211
    }
  ]
}
```

Required: `businessName`, `businessType`, `contactEmail`, `contactPhone`.
`businessType` ∈ `INDIVIDUAL`, `PROPRIETORSHIP`, `PARTNERSHIP`, `PRIVATE_LIMITED`, `LLP`, `OTHER`.
`contactPhone` matches `^\+?[0-9]{8,15}$`. `postalCode` is a 6-digit Indian PIN.
`documentType` ∈ `GST_CERTIFICATE`, `PAN_CARD`, `BANK_PROOF`, `ADDRESS_PROOF`, `OTHER`.

Response `201`:

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "applicationId": "cd44...",
    "status": "PENDING_APPROVAL",
    "submittedAt": "2026-12-10T09:00:00Z",
    "documents": []
  }
}
```

Statuses: `201`, `401`, `409` (already applied), `422`.

## 2. Withdraw

`POST /api/v1/sellers/me/application/withdraw` → `200` with `ApplicationResponse`.
Statuses: `200`, `404`, `409` (not pending).

## 3–4. Own profile

`GET /api/v1/sellers/me` → `200` `SellerResponse`:

```json
{
  "data": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "authUserId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "businessName": "Priya Textiles",
    "legalName": "Priya Textiles Pvt Ltd",
    "businessType": "PRIVATE_LIMITED",
    "contactEmail": "seller@priyatextiles.in",
    "contactPhone": "+919876543210",
    "supportEmail": "support@priyatextiles.in",
    "gstin": "29ABCDE1234F1Z5",
    "pan": "ABCDE1234F",
    "address": { "line1": "12 MG Road", "line2": "Unit 4", "city": "Bengaluru",
                 "state": "Karnataka", "postalCode": "560001", "countryCode": "IN" },
    "status": "APPROVED",
    "fulfilmentType": "SELLER_FULFILLED",
    "approvedAt": "2026-12-10T09:30:00Z",
    "approvedBy": "aa11...",
    "suspendedAt": null,
    "suspensionReasonCode": null,
    "deactivatedAt": null,
    "createdAt": "2026-12-10T09:00:00Z",
    "updatedAt": "2026-12-10T09:30:00Z",
    "latestApplication": { "applicationId": "cd44...", "status": "APPROVED" },
    "documents": []
  }
}
```

`status` ∈ `PENDING_APPROVAL`, `APPROVED`, `SUSPENDED`, `REJECTED`, `DEACTIVATED`.
`fulfilmentType` ∈ `SELLER_FULFILLED`, `PLATFORM_ARRANGED`.

`PUT /api/v1/sellers/me` body: `businessName` (required), `legalName`, `contactEmail`
(required), `contactPhone` (required), `supportEmail`, `gstin`, `pan`, `address`,
`fulfilmentType`. → `200`.

Statuses: `200`, `403` (suspended/deactivated may not edit), `404` (no seller), `422`.

## 5–7. Documents

`POST /api/v1/sellers/me/documents` body = one document object from the apply list above
(all fields required, `sizeBytes > 0`). → `201` `DocumentResponse`:

```json
{
  "documentId": "ee55...",
  "documentType": "GST_CERTIFICATE",
  "fileName": "gst.pdf",
  "contentType": "application/pdf",
  "sizeBytes": 48211,
  "status": "PENDING",
  "uploadedAt": "2026-12-10T09:00:00Z",
  "reviewedAt": null,
  "rejectionReason": null
}
```

The storage key is never returned. The frontend uploads the file to object storage first and
sends only metadata (there is no file-upload endpoint in this service).

`GET /api/v1/sellers/me/documents` → `200` list.
`DELETE /api/v1/sellers/me/documents/{documentId}` → `204`.

Statuses: `200/201/204`, `404` (not yours), `422`.

## 8–12. Admin read

`GET /api/v1/admin/sellers?status=PENDING_APPROVAL&query=priya&page=0&size=20&sort=businessName`
→ `200` list of `SellerResponse`.

`GET /api/v1/admin/sellers/{sellerId}` → `200` `SellerResponse`.
`GET /api/v1/admin/sellers/{sellerId}/history` → `200` list of:

```json
{
  "fromStatus": null,
  "toStatus": "PENDING_APPROVAL",
  "reasonCode": "SUBMITTED",
  "reason": null,
  "actorAuthUserId": "3c9a...",
  "actorRole": "CUSTOMER",
  "correlationId": "...",
  "occurredAt": "2026-12-10T09:00:00Z"
}
```

`GET /{sellerId}/documents` → `200` list of `DocumentResponse`.
`GET /{sellerId}/documents/{documentId}/url` → `200`:

```json
{ "data": { "documentId": "ee55...", "url": "https://...", "expiresAt": "2026-12-10T10:15:00Z" } }
```

Statuses: `200`, `403`, `404`.

## 13–18. Admin decisions

Review a document — `PUT /api/v1/admin/sellers/{sellerId}/documents/{documentId}/review`:

```json
{ "status": "VERIFIED", "rejectionReason": null }
```

`status` ∈ `PENDING`, `VERIFIED`, `REJECTED`.

Approve — `POST /{sellerId}/approve`, optional body `{ "note": "All documents verified" }` or no body.

Reject — `POST /{sellerId}/reject`:

```json
{ "reasonCode": "DOCUMENTS_INVALID", "reason": "GST certificate is unreadable" }
```

`reasonCode` ∈ `DOCUMENTS_INVALID`, `BUSINESS_NOT_ELIGIBLE`, `DUPLICATE_ACCOUNT`,
`POLICY_VIOLATION`, `OTHER`.

Suspend — body:

```json
{ "reasonCode": "POLICY_VIOLATION", "reason": "Repeated late dispatch", "blockFulfilment": true }
```

`reason` is required.

Reinstate — `POST /{sellerId}/reinstate`, optional body `{ "note": "..." }`.
Deactivate — `POST /{sellerId}/deactivate`, body `{ "reason": "Seller requested closure" }`.

All return `200` `SellerStatusChangeResponse`:

```json
{
  "data": {
    "sellerId": "7b3e...",
    "status": "APPROVED",
    "approvedAt": "2026-12-10T09:30:00Z",
    "approvedBy": "aa11...",
    "changedAt": "2026-12-10T09:30:00Z"
  }
}
```

Statuses: `200`, `403` (missing `seller.approve`), `409` (invalid transition), `422`.

## Seller identity for other services

The seller id is resolved from the authenticated user. The seller service exposes
`GET /internal/v1/sellers/by-user/{authUserId}/eligibility` for catalog, commission and
shipping. The frontend cannot call it. Catalog product/variant/image calls work only when the
caller is an APPROVED seller; otherwise they return 400/403 from catalog.
