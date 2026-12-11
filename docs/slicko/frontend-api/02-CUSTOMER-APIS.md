# 02 – Customer APIs (`slicko-user`)

Gateway routes: `Path=/api/v1/users/**,/api/v1/admin/customers/**` → `lb://slicko-user`.

## Endpoints

| # | Method | Path | Auth | Role | Notes |
|---|---|---|---|---|---|
| 1 | GET | `/api/v1/users/me` | Bearer | any | Own profile |
| 2 | PUT | `/api/v1/users/me` | Bearer | any | Full update |
| 3 | PATCH | `/api/v1/users/me` | Bearer | any | Partial update |
| 4 | GET | `/api/v1/users/me/addresses` | Bearer | any | Paged list |
| 5 | POST | `/api/v1/users/me/addresses` | Bearer | any | Create |
| 6 | GET | `/api/v1/users/me/addresses/{addressId}` | Bearer | any | Own address |
| 7 | PUT | `/api/v1/users/me/addresses/{addressId}` | Bearer | any | Update |
| 8 | DELETE | `/api/v1/users/me/addresses/{addressId}` | Bearer | any | Soft delete |
| 9 | PUT | `/api/v1/users/me/addresses/{addressId}/default` | Bearer | any | Set default |
| 10 | GET | `/api/v1/admin/customers` | Bearer | `customer.read` | Search |
| 11 | GET | `/api/v1/admin/customers/{customerId}` | Bearer | `customer.read` | Detail |

Customer identity comes only from the JWT `sub`. The frontend never sends a customer id.

---

## Profile

`GET /api/v1/users/me` → `200`:

```json
{
  "data": {
    "customerId": "1f2e3d4c-5b6a-4789-8abc-def012345678",
    "firstName": "Priya",
    "lastName": "Sharma",
    "displayName": "Priya S.",
    "email": "priya@example.com",
    "emailVerified": true,
    "phone": "+919876543210",
    "avatarKey": "avatars/u1.png",
    "marketingOptIn": false,
    "status": "ACTIVE",
    "createdAt": "2026-12-01T09:00:00Z",
    "updatedAt": "2026-12-10T09:00:00Z"
  },
  "meta": { "correlationId": "..." }
}
```

`PUT /api/v1/users/me` and `PATCH /api/v1/users/me` take:

```json
{
  "firstName": "Priya",
  "lastName": "Sharma",
  "displayName": "Priya S.",
  "phone": "+919876543210",
  "avatarKey": "avatars/u1.png",
  "marketingOptIn": true
}
```

| Field | Type | Required | Rules |
|---|---|---|---|
| firstName | string | no | 1–60 |
| lastName | string | no | 1–60 |
| displayName | string | no | 1–80 |
| phone | string | no | 8–20 |
| avatarKey | string | no | max 512 (object-storage key) |
| marketingOptIn | boolean | no | |

`PUT` replaces the profile (omitted fields become null/default); `PATCH` changes only the
supplied fields. Statuses: `200`, `401`, `422`.

## Addresses

`GET /api/v1/users/me/addresses?page=0&size=20&sort=createdAt,desc` → `200`:

```json
{
  "data": [
    {
      "addressId": "aa11bb22-cc33-4d44-8e55-ff6677889900",
      "label": "Home",
      "recipientName": "Priya Sharma",
      "phone": "+919876543210",
      "line1": "12 MG Road",
      "line2": "Flat 4B",
      "landmark": "Near Metro",
      "city": "Bengaluru",
      "state": "Karnataka",
      "postalCode": "560001",
      "countryCode": "IN",
      "addressType": "HOME",
      "isDefault": true,
      "createdAt": "2026-12-01T09:00:00Z"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

Create body (`POST`):

```json
{
  "label": "Home",
  "recipientName": "Priya Sharma",
  "phone": "+919876543210",
  "line1": "12 MG Road",
  "line2": "Flat 4B",
  "landmark": "Near Metro",
  "city": "Bengaluru",
  "state": "Karnataka",
  "postalCode": "560001",
  "addressType": "HOME",
  "makeDefault": true
}
```

| Field | Type | Required | Rules |
|---|---|---|---|
| label | string | no | max 40 |
| recipientName | string | yes | 1–80 |
| phone | string | yes | 1–20 |
| line1 | string | yes | 5–200 |
| line2 | string | no | max 200 |
| landmark | string | no | max 120 |
| city | string | yes | 1–80 |
| state | string | yes | 1–80 |
| postalCode | string | yes | 4–10 digits |
| addressType | enum | no | `HOME`, `WORK`, `OTHER` |
| makeDefault | boolean | no | |

Update body (`PUT`) is the same fields, all optional (no `@NotBlank`).
`DELETE` → `204`. `PUT /{addressId}/default` → `200` with the address.

Statuses: `200/201/204`, `401`, `404` (not your address), `422`.

## Admin customers

`GET /api/v1/admin/customers?query=priya&page=0&size=20` → `200`:

```json
{
  "data": [
    {
      "customerId": "1f2e3d4c-5b6a-4789-8abc-def012345678",
      "firstName": "Priya",
      "lastName": "Sharma",
      "email": "priya@example.com",
      "phoneMasked": "****3210",
      "status": "ACTIVE"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

`GET /api/v1/admin/customers/{customerId}` → `200` with `{ profile, addresses[] }`.

The path parameter is the customer public id (`customerId`), not the auth user id.
Statuses: `200`, `403`, `404`.
