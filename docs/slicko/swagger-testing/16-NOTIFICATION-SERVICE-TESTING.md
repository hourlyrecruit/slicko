# 16 — Notification Service Testing

## Service overview

The notification service stores event-driven notifications (mostly email), user preferences
and templates. Notifications are generated from domain events (order confirmed, shipped,
delivered, refunded, seller approved, password reset, verification). There is no public
"send notification" API for customers.

- **Port:** 8091. **Base URL (direct):** `http://localhost:8091`
- **Swagger UI:** `http://localhost:8091/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8091/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/notifications/**`, `/api/v1/notification-preferences`, `/api/v1/admin/notifications/**`, `/api/v1/admin/notification-templates/**`)

## Dependencies

- Postgres (notification database): `notifications`, `notification_templates`, `notification_preferences`, `delivery_attempts`, `processed_events`, `outbox_events`. Migrations: `V1__init.sql`, `V2__align_schema_with_service_document.sql`.
- Kafka consumers for domain events. SMTP settings (`SMTP_HOST`, `SMTP_PORT` default 1025 per config) for actual email delivery. The local Docker stack uses the mail sink Mailpit (`SMTP_HOST=mailpit`, SMTP on host port 1025, mail API on port 8025), so local sends arrive in the sink. See "Local delivery behaviour" below.
- Templates are seeded by migration (check template codes in DB).

## Authentication and permissions

- My notifications/preferences: authenticated user (owner only).
- Admin notifications list: `order.read.all`.
- Templates list/update and resend: `SUPER_ADMIN` role (`hasRole('SUPER_ADMIN')`).

Query params for lists: `type` optional string, `status` optional `NotificationStatus`, `page` default 0, `size` default 20 (max 100 per `PagedResponse.MAX_SIZE`).

`NotificationResponse`: `notificationId`, `eventType`, `templateCode`, `subject`, `status`, `skipReason`, `sentAt`, `createdAt`, `resendOf`, `body`.

---

## Local delivery behaviour (verified 2026-12-11)

With the local mail sink (Mailpit, SMTP on host port 1025, web UI/API on port 8025), the service sends email through SMTP and the mail appears in the sink. A successful send sets the notification to `SENT` and writes a `SUCCESS` delivery attempt. The Docker stack in `docker-compose.yml` sets `SMTP_HOST=mailpit` and `SMTP_PORT=1025` for this service. Read received mail with `GET http://localhost:8025/api/v1/messages`.

Without an SMTP host, delivery attempts fail. A transient failure leaves the notification in `PENDING` for retry and writes a `FAILURE` attempt (for example `PROVIDER_UNAVAILABLE` when the SMTP host does not resolve). Only a permanent failure, or retries exhausted, sets the notification to `FAILED`.

Resend (NOTIFICATION-API-008) accepts only `FAILED` notifications. It returns 201 with a new notification row that sets `resendOf` to the original ID and then attempts delivery of the new row. The original row stays unchanged. Resend of a `PENDING` or `SENT` row returns 409 `INVALID_STATE_TRANSITION`. Missing `reason` returns 422 and an unknown ID returns 404.

Verified 2026-12-11: resend of a `FAILED` test notification with a bad SMTP host returned 201, new row `PENDING` with a `FAILURE / PROVIDER_UNAVAILABLE` attempt. After Mailpit SMTP was restored, resend of the same `FAILED` row returned 201, new row `SENT` with `resendOf` set, and the mail was present in the sink.

## NOTIFICATION-API-001 — List my notifications

- **Method / endpoint:** `GET /api/v1/notifications`
- **Role / permission:** Authenticated user.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Query parameters:** `type`, `status`, `page`, `size` (above).
- **Preconditions:** An event produced a notification for Customer A (for example a confirmed order or password-reset request). Without events the list is legitimately empty.
- **Expected status:** 200.
- **Expected response:** paged shape `{"data": [NotificationResponse...], "meta": {"correlationId": "...", "page": 0, "size": 20, "totalElements": N, "totalPages": ...}}`. Owner-only: Customer B never sees A's rows.
- **Database verification:** `notifications` rows for the user match `eventType`/`templateCode`.
- **Business outcome:** Customer can review message history.

Negative: no token → 401. `size=101` → clamped or 422 (record actual).

## NOTIFICATION-API-002 — Get one notification

- **Method / endpoint:** `GET /api/v1/notifications/{notificationId}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `notificationId` (UUID from NOTIFICATION-API-001).
- **Expected status:** 200 with full `NotificationResponse` including `body`.
- **Business outcome:** Message detail readable.

Authorization: Customer B → 403/404. Unknown UUID → 404.
Note: there is **no mark-read endpoint** in the customer controller (**NOT IMPLEMENTED** — read state, if any, comes from status fields set by the delivery pipeline; do not invent a PATCH call).

## NOTIFICATION-API-003 — Get my preferences

- **Method / endpoint:** `GET /api/v1/notification-preferences`
- **Role / permission:** Authenticated user.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Expected status:** 200 with `PreferenceResponse` (`emailTransactional`, `emailMarketing`, `orderUpdates`, `productUpdates` booleans). New user → defaults row (record actual defaults).
- **Business outcome:** Preference baseline confirmed before update tests.

## NOTIFICATION-API-004 — Update my preferences

- **Method / endpoint:** `PUT /api/v1/notification-preferences`
- **Role / permission:** Authenticated user.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`PreferencesRequest`: all fields optional booleans; null = keep current):

```json
{ "emailMarketing": false, "productUpdates": false }
```

- **Expected status:** 200 with updated `PreferenceResponse`; omitted fields unchanged (verify NOTIFICATION-API-003).
- **Database verification:** `notification_preferences` row updated for the user only.
- **Business outcome:** Marketing off; transactional/order messages still allowed.

Rules to verify: setting `emailTransactional: false` may be rejected (`TRANSACTIONAL_EMAIL_REQUIRED` error code exists) — record actual response. Re-enable marketing afterwards (`emailMarketing: true`) for later tests.

## NOTIFICATION-API-005 — Admin list notifications

- **Method / endpoint:** `GET /api/v1/admin/notifications`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** `type`, `status`, `page`, `size`.
- **Expected status:** 200 paged list across users. CUSTOMER → 403.

## NOTIFICATION-API-006 — List templates (admin)

- **Method / endpoint:** `GET /api/v1/admin/notification-templates`
- **Role / permission:** `SUPER_ADMIN`.
- **Headers:** `Authorization: Bearer <super-admin-token>`
- **Query parameters:** `page` (0), `size` (20).
- **Expected status:** 200 paged `TemplateResponse` (`templateCode`, `eventType`, `channel`, `recipientType`, `subjectTemplate`, `bodyTemplate`, `locale`, `version`, `active`, `description`, `updatedAt`). Seeded templates present.
- **Business outcome:** Template catalog confirmed. ADMIN (non-super) → 403.

## NOTIFICATION-API-007 — Update template (admin)

- **Method / endpoint:** `PUT /api/v1/admin/notification-templates/{templateCode}`
- **Role / permission:** `SUPER_ADMIN`.
- **Headers:** `Authorization: Bearer <super-admin-token>`, `Content-Type: application/json`
- **Request body** (`TemplateRequest`): subjectTemplate 1–200 required; bodyTemplate 1–20000 required; activate optional boolean:

```json
{ "subjectTemplate": "Your order {orderNumber} is confirmed", "bodyTemplate": "Hi {firstName}, order {orderNumber} is confirmed.", "activate": true }
```

Use only placeholders the template already supports; unknown placeholders are rejected (`UNKNOWN_PLACEHOLDER`). Copy existing placeholder style from NOTIFICATION-API-006 output.
- **Preconditions:** Pick a low-risk template; note `version` before the change.
- **Expected status:** 200 with updated `TemplateResponse`; `version` increments (record actual), `updatedAt` changes.
- **Database verification:** `notification_templates` row updated; old version preserved or overwritten per code (record actual).
- **Business outcome:** New emails use the new wording. Restore the original subject/body after the test.

Negative: empty subjectTemplate → 422. Unknown templateCode → 404. CUSTOMER token → 403.

## NOTIFICATION-API-008 — Resend notification (admin)

- **Method / endpoint:** `POST /api/v1/admin/notifications/{notificationId}/resend`
- **Role / permission:** `SUPER_ADMIN`.
- **Headers:** `Authorization: Bearer <super-admin-token>`, `Content-Type: application/json`
- **Request body** (`ResendRequest`): reason required max 500:

```json
{ "reason": "Customer reported missing email - local test" }
```

- **Preconditions:** A `FAILED` notification exists. Resend accepts only `FAILED` rows; a `PENDING` or `SENT` row returns 409. With the local mail sink (Mailpit), set `SMTP_HOST=mailpit` so the resent mail arrives in the sink. To verify the failed path, resend once with a bad SMTP host and check the `FAILURE` attempt, then restore Mailpit and resend the same `FAILED` row.
- **Steps:** Resend, then list again (NOTIFICATION-API-005 or 001 as owner).
- **Expected status:** 201 (verified 2026-12-11).
- **Expected response:** new notification row with `resendOf` = original ID (verify in list/DB).
- **Database verification:** `notifications` new row + `delivery_attempts` rows for send tries; original row untouched.
- **Business outcome:** Customer gets the message again without duplicating the original.

Negative: missing reason → 422. Unknown ID → 404. CANONICAL check: resending a SKIPPED notification (preference-off) — record whether it sends or skips again.

## Event-driven generation checks (not direct APIs)

Prove generation by triggering the upstream event, then checking NOTIFICATION-API-001:

| Trigger | Expected notification (record actual templateCode/status) |
|---|---|
| ORDER-API-001 checkout + PAYMENT-API-002 verify | Order-confirmation email to customer |
| SHIPPING-API-005/006 dispatch + tracking | Shipment/tracking email to customer |
| SHIPPING-API-007 delivered | Delivery email |
| PAYMENT-API-007 refund | Refund email |
| SELLER-API-013 approve | Seller approval email to seller user |
| AUTH-API-007 forgot password | Reset email (auth service mail) |

If an event produces no notification, check: template active? preference category off? Kafka consumer lag? Record template code + skipReason from the DB row (`notifications.skip_reason`) before calling it a defect.

## Delivery attempts verification (DB)

```sql
select * from delivery_attempts where notification_id = '<uuid>' order by created_at;
```

Each send try is a row (channel, status, error). With Mailpit (`SMTP_HOST=mailpit`), a successful send writes a `SUCCESS` attempt and sets the notification to `SENT`. A failed send writes a `FAILURE` attempt; check `error_code` (for example `PROVIDER_UNAVAILABLE`) to tell a mail-sink problem from a product defect. Record attempt status values exactly.

## Cleanup

Restore template (NOTIFICATION-API-007), restore preferences (NOTIFICATION-API-004), delete local test notifications/attempts/preferences rows only.

## Known limitations

- No mark-read/unread endpoint, no push/SMS channels in the customer API (email-centric; channel values come from templates) (**NOT IMPLEMENTED** for read-state API).
- No customer-facing send/test-email endpoint.
- Template create/delete APIs do not exist — only list + update (**NOT IMPLEMENTED**).
- Delivery depends on SMTP config. With the local mail sink (Mailpit, `SMTP_HOST=mailpit`), sends succeed, the notification becomes `SENT`, and the mail appears in the sink. With a bad SMTP host, the attempt fails (`FAILURE`, for example `PROVIDER_UNAVAILABLE`) and the retry rules below apply.
