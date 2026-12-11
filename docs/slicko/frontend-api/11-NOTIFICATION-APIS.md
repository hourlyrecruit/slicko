# 11 – Notification APIs (`slicko-notification`)

Gateway routes:

| Pattern | Service |
|---|---|
| `/api/v1/notifications/**`, `/api/v1/notification-preferences` | `lb://slicko-notification` |
| `/api/v1/admin/notifications/**`, `/api/v1/admin/notification-templates/**` | `lb://slicko-notification` |

List endpoints return `PagedResponse`:

```json
{ "data": [ ... ], "meta": { "correlationId": "...", "page": 0, "size": 20,
                              "totalElements": 5, "totalPages": 1 } }
```

Single resources return `{ data, meta }`.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | GET | `/api/v1/notifications` | Bearer | Own history |
| 2 | GET | `/api/v1/notifications/{notificationId}` | Bearer | Owner or ADMIN |
| 3 | GET | `/api/v1/notification-preferences` | Bearer | Own preferences |
| 4 | PUT | `/api/v1/notification-preferences` | Bearer | Update |
| 5 | GET | `/api/v1/admin/notifications` | `order.read.all` | Search all |
| 6 | GET | `/api/v1/admin/notification-templates` | SUPER_ADMIN | List templates |
| 7 | PUT | `/api/v1/admin/notification-templates/{templateCode}` | SUPER_ADMIN | Update/version |
| 8 | POST | `/api/v1/admin/notifications/{notificationId}/resend` | SUPER_ADMIN | → 201 |

---

## 1. Own notification history

`GET /api/v1/notifications?type=ORDER_CONFIRMED&status=SENT&page=0&size=20`

`type` is the event type string (for example `ORDER_CONFIRMED`, `PAYMENT_SUCCESSFUL`,
`SELLER_ORDER_CONFIRMED`, `SHIPMENT_DELIVERED`). `status` ∈ `PENDING`, `SENT`, `FAILED`,
`SKIPPED`.

Response:

```json
{
  "data": [
    {
      "notificationId": "aa11...",
      "eventType": "ORDER_CONFIRMED",
      "templateCode": "ORDER_CONFIRMED_EMAIL",
      "subject": "Your Slicko order is confirmed",
      "status": "SENT",
      "skipReason": null,
      "sentAt": "2026-12-10T09:02:00Z",
      "createdAt": "2026-12-10T09:02:00Z",
      "resendOf": null
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

`skipReason` ∈ `TEMPLATE_NOT_FOUND`, `PREFERENCE_OFF`, `INVALID_RECIPIENT`.
The message body is omitted from lists. Statuses: `200`, `401`, `422`.

## 2. Notification detail

`GET /api/v1/notifications/{notificationId}` → `200` with the item plus `body`:

```json
{
  "data": {
    "notificationId": "aa11...",
    "eventType": "ORDER_CONFIRMED",
    "templateCode": "ORDER_CONFIRMED_EMAIL",
    "subject": "Your Slicko order is confirmed",
    "status": "SENT",
    "sentAt": "2026-12-10T09:02:00Z",
    "createdAt": "2026-12-10T09:02:00Z",
    "body": "Hello Priya, your order ORD-2026-... is confirmed."
  }
}
```

Owner only; `ADMIN`/`SUPER_ADMIN` may read any id. Statuses: `200`, `403`, `404`.

## 3–4. Preferences

`GET /api/v1/notification-preferences` → `200`:

```json
{
  "data": {
    "emailTransactional": true,
    "emailMarketing": false,
    "orderUpdates": true,
    "productUpdates": false
  }
}
```

`PUT /api/v1/notification-preferences` body:

```json
{ "emailTransactional": true, "emailMarketing": false, "orderUpdates": true, "productUpdates": false }
```

All fields optional booleans. `emailTransactional` may be sent as `true`; sending `false`
returns `422` because transactional mail cannot be disabled. Statuses: `200`, `422`.

## 5. Admin search

`GET /api/v1/admin/notifications?type=&status=&page=0&size=20` → `PagedResponse`, requires
`order.read.all`. Statuses: `200`, `403`, `422`.

## 6–7. Templates

`GET /api/v1/admin/notification-templates?page=0&size=20` → `PagedResponse` of:

```json
{
  "templateCode": "ORDER_CONFIRMED_EMAIL",
  "channel": "EMAIL",
  "version": 3,
  "subjectTemplate": "Your Slicko order {{orderNumber}} is confirmed",
  "bodyTemplate": "Hello {{firstName}}, ...",
  "active": true,
  "updatedAt": "2026-12-10T09:00:00Z"
}
```

`PUT /api/v1/admin/notification-templates/{templateCode}` body:

```json
{
  "subjectTemplate": "Your Slicko order {{orderNumber}} is confirmed",
  "bodyTemplate": "Hello {{firstName}}, your order is confirmed.",
  "activate": true
}
```

`subjectTemplate` 1–200, `bodyTemplate` 1–20000. Creates a new version when the template
changes. Response `200` with the new version. Statuses: `200`, `403`, `404`, `422`.

## 8. Resend

`POST /api/v1/admin/notifications/{notificationId}/resend`

```json
{ "reason": "Customer did not receive the email" }
```

`reason` required, max 500. Creates a new notification that references the original
(`resendOf`). Response `201` with the new notification. Statuses: `201`, `403`, `404`, `422`.
