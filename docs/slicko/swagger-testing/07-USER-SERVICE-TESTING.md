# 07 — User Service Testing

## Service overview

The user service owns customer profiles and delivery addresses. Checkout reads addresses from
this service through an internal call. One profile exists per auth user.

- **Port:** 8082. **Base URL (direct):** `http://localhost:8082`
- **Swagger UI:** `http://localhost:8082/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8082/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/users/**`, `/api/v1/admin/customers/**`)

## Dependencies

- Postgres (user database): `customer_profiles`, `customer_addresses`, `outbox_events`, `processed_events`. Migration: `V1__init.sql`.
- Auth service events create/sync the profile. If `GET /api/v1/users/me` returns 404 after registration, create the profile with PUT (USER-API-002).
- Eureka (8761). Internal address lookups for checkout need `INTERNAL_SERVICE_TOKEN` on both services.

## Authentication requirements

All customer endpoints need a customer JWT and act only on the token owner.
Admin customer endpoints need the `customer.read` permission (`@PreAuthorize("hasAuthority('customer.read')")`).

## Roles and permissions

- Customer endpoints: any authenticated user (in practice CUSTOMER); ownership enforced in service layer.
- Admin list/detail: `customer.read`. Gateway also allows ADMIN/SUPPORT roles on `/api/v1/admin/**`.

## Test accounts needed

Customer A (owner), Customer B (ownership tests), Admin with `customer.read`.

## Required test data

- Customer A profile data and at least two addresses (one default).
- Customer B profile for cross-access tests.

## Common shapes

`ProfileResponse`: `customerId`, `firstName`, `lastName`, `displayName`, `email`, `emailVerified`, `phone`, `avatarKey`, `marketingOptIn`, `status`.
`AddressResponse`: `addressId`, `label`, `recipientName`, `phone`, `line1`, `line2`, `landmark`, `city`, `state`, `postalCode`, `countryCode`, `isDefault`.

---

## USER-API-001 — Get my profile

- **Method / endpoint:** `GET /api/v1/users/me`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** Customer A registered and logged in.
- **Expected status:** 200.
- **Expected response:** `ProfileResponse` for Customer A (`email` matches login email).
- **Database verification:** `select * from customer_profiles where auth_user_id = '<userId>';` (column name per schema; use `\d customer_profiles` if unsure).
- **Business outcome:** Profile readable; baseline for update tests.

Negative: no token → 401. If profile was never synced, 404 is possible — then run USER-API-002 first.

## USER-API-002 — Replace my profile (PUT)

- **Method / endpoint:** `PUT /api/v1/users/me`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`UpdateProfileRequest`: firstName 1–60, lastName 1–60, displayName 1–80, phone 8–20, avatarKey max 512, marketingOptIn boolean; all optional for PATCH, PUT sends the full profile):

```json
{ "firstName": "Asha", "lastName": "Test", "displayName": "Asha T", "phone": "9876543210", "marketingOptIn": true }
```

- **Preconditions:** Customer A logged in.
- **Expected status:** 200.
- **Expected response:** updated `ProfileResponse`.
- **Database verification:** `customer_profiles` row updated; `updated_at` changed.
- **Business outcome:** Full profile replace saved. This also creates the profile when USER-API-001 returned 404.

## USER-API-003 — Update my profile (PATCH)

- **Method / endpoint:** `PATCH /api/v1/users/me`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body:** same `UpdateProfileRequest`; send only changed fields:

```json
{ "displayName": "Asha T2" }
```

- **Expected status:** 200. Only `displayName` changes; other fields keep prior values (verify with USER-API-001).
- **Database verification:** other columns unchanged.
- **Business outcome:** Partial update works without resending all fields.

Negative: phone shorter than 8 chars → 422. Empty body → 422 or no-op 200 (record actual).

## USER-API-004 — List my addresses

- **Method / endpoint:** `GET /api/v1/users/me/addresses`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** At least one address created (USER-API-005) or empty list expected.
- **Expected status:** 200 with `data` list (possibly empty).
- **Expected response:** each item is an `AddressResponse`; at most one has `isDefault: true`.
- **Business outcome:** Address book baseline for checkout tests.

## USER-API-005 — Create address

- **Method / endpoint:** `POST /api/v1/users/me/addresses`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`CreateAddressRequest`): label max 40; recipientName 1–80 required; phone 1–20 required; line1 5–200 required; line2 max 200; landmark max 120; city/state 1–80 required; postalCode `^[0-9]{4,10}$` required; makeDefault optional boolean.

```json
{
  "label": "Home",
  "recipientName": "Asha Test",
  "phone": "9876543210",
  "line1": "12 MG Road",
  "city": "Pune",
  "state": "Maharashtra",
  "postalCode": "411001",
  "makeDefault": true
}
```

- **Preconditions:** Customer A logged in.
- **Expected status:** 201 (record actual; many builds return 200 — record what you see).
- **Expected response:** created `AddressResponse` with `addressId`; `isDefault: true` when `makeDefault` was true.
- **Database verification:** new `customer_addresses` row owned by Customer A; previous default cleared if `makeDefault` true.
- **Business outcome:** Checkout can use this `addressId`. Save it for [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md) Step 2.

Negative: postalCode with letters → 422. line1 under 5 chars → 422. Missing recipientName → 422. Duplicate create (same body again) creates a second address (no idempotency key on this API) — note it, do not expect dedupe.

## USER-API-006 — Get one address

- **Method / endpoint:** `GET /api/v1/users/me/addresses/{addressId}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `addressId` (UUID from USER-API-005).
- **Expected status:** 200, `AddressResponse` matches the created address.
- **Database verification:** row values match.

Authorization: Customer B token → 403 or 404. Unknown UUID → 404. No token → 401.

## USER-API-007 — Update address

- **Method / endpoint:** `PUT /api/v1/users/me/addresses/{addressId}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`UpdateAddressRequest`: same fields as create, all optional except validation rules still apply):

```json
{ "phone": "9123456780", "landmark": "Near station" }
```

- **Expected status:** 200 with updated `AddressResponse`.
- **Database verification:** row updated; ownership unchanged.
- **Business outcome:** Address correction saved. Note: PUT here accepts partial fields per DTO (all optional).

## USER-API-008 — Delete address

- **Method / endpoint:** `DELETE /api/v1/users/me/addresses/{addressId}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** A non-default test address exists (create a second address first).
- **Expected status:** 200 or 204 (record actual). Follow-up GET → 404.
- **Database verification:** row gone from `customer_addresses`.
- **Business outcome:** Address removed from the book.

Negative: deleting the default/only address may be rejected or leave no default (record actual). Second DELETE → 404. Customer B token → 403/404.
Warning: checkout with a deleted `addressId` must fail later (covered in order tests).

## USER-API-009 — Set default address

- **Method / endpoint:** `PUT /api/v1/users/me/addresses/{addressId}/default`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** Two addresses exist (USER-API-005 plus one more).
- **Steps:** Call default on the second address, then USER-API-004.
- **Expected status:** 200.
- **Expected response:** exactly one address has `isDefault: true` — the second one.
- **Database verification:** `customer_addresses` shows one default row for the customer.
- **Business outcome:** Default flips without duplicates.

## USER-API-010 — Admin search customers

- **Method / endpoint:** `GET /api/v1/admin/customers`
- **Role / permission:** `customer.read`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** search/pagination per Swagger schema (check the live schema; typical `page`, `size`, and a search term).
- **Expected status:** 200 as admin with `customer.read`; list contains Customer A (`CustomerSummaryResponse`: `customerId`, `firstName`, `lastName`, `email`, `phoneMasked`, `status`).
- **Database verification:** masked phone only — full phone must not appear in admin summary.
- **Business outcome:** Support can find customers without seeing full phone numbers.

Authorization: CUSTOMER token → 403. Admin without `customer.read` → 403.

## USER-API-011 — Admin customer detail

- **Method / endpoint:** `GET /api/v1/admin/customers/{customerId}`
- **Role / permission:** `customer.read`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Path variables:** `customerId` (from USER-API-010; this is the **profile customer ID**, not the auth user ID — copy it from the customer list or from `GET /users/me`). Using the auth user ID returns 404 `PROFILE_NOT_FOUND`.
- **Expected status:** 200.
- **Expected response** (`CustomerDetailResponse`): `profile` (`ProfileResponse`) + `addresses[]` (`AddressResponse`).
- **Database verification:** addresses match Customer A's rows.
- **Business outcome:** Admin sees full customer context.

Negative: unknown ID → 404. CUSTOMER token → 403.

## Internal endpoints (not customer APIs)

- `GET /internal/v1/users/{authUserId}` — profile lookup used by other services.
- `GET /internal/v1/users/{authUserId}/addresses/{addressId}` — address lookup used by checkout.

Negative test: customer JWT without `X-Internal-Service-Token` → 401. Gateway path → denied.

## Known limitations

- No customer delete/deactivate API (**NOT IMPLEMENTED**).
- No avatar file upload endpoint; `avatarKey` is a storage key string only (**PENDING** file upload).
- Address count limit: none documented in code; do not assume one.
- Postal code pattern allows 4–10 digits here, while seller addresses require a 6-digit Indian PIN. The two services differ — test each against its own rule.
