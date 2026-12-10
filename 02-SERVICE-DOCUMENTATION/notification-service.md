# Notification Management Service

**Service:** `notification-service` · **Database:** `notification_db` · **Port (local):** 8091

**Purpose:** turn business events into customer, seller and admin communication — with templates, delivery attempts, retries and preferences — without ever becoming the source of business state.

**Related:** [kafka-events](../04-INTEGRATION/kafka-events.md) · [integration workflows](../04-INTEGRATION/integration-workflows.md) · [database overview](../03-DATABASE-DESIGN/database-overview.md)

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

Every significant business event — registration, seller approval, order confirmation, shipment, refund, settlement — should reach the right person once, with the right content, and leave a record of whether it was delivered. This service owns that responsibility and nothing else.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Event consumption | Consume business events from every producing service |
| Template selection | Resolve the template for an event, channel and recipient type |
| Rendering | Render subject and body with event data, escaping user content |
| Deduplication | One notification per event and recipient, even under repeated delivery |
| Delivery | Send email through a provider port, record every attempt |
| Retry | Bounded retries with backoff for transient failures |
| Preferences | Honour opt-outs for non-essential messages, always send transactional ones |
| History | Provide recipients with their own notification history |

### 1.3 Scope

Included: templates, rendering, email delivery, attempts, retries, preferences, history APIs, admin template management.

Excluded: SMS and push (`Not in MVP Scope` — PD-28), marketing campaigns (`Not in MVP Scope`), in-app realtime messaging, notification scheduling beyond retry, provider webhook handling for bounces (`Pending Decision` PD-27).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Email provider | Actual delivery |
| Depended on by | All business services | They publish events; they never send email directly |
| Depended on by | Customer and seller portals | Notification history and preferences |

The service has no synchronous dependency on any business service: recipient details arrive inside event payloads. That keeps notification outages from blocking commerce.

## 2. Functional requirements

### F-NOT-01 — Consume an event and create a notification

| Aspect | Detail |
|---|---|
| Description | On a business event, create one notification per intended recipient |
| Actors | System |
| Preconditions | Event type is mapped to at least one template |
| Main workflow | Deduplicate by `eventId + recipient + templateCode` → resolve template → render → insert `notifications` (`PENDING`) → attempt delivery → record outcome |
| Validation | Recipient email present and syntactically valid; template active; event payload contains the fields the template requires |
| Outcome | One `SENT` or `FAILED` notification row per recipient |
| Failures | Missing template → notification `SKIPPED` with reason `TEMPLATE_NOT_FOUND` and an alert; invalid recipient → `SKIPPED` with `INVALID_RECIPIENT`; render error → `FAILED` |
| Business rules | Duplicate event delivery must not send a second email. A missing template must never break the business flow. The service never re-derives business data; it renders what the event provides |

### F-NOT-02 — Template resolution and rendering

| Aspect | Detail |
|---|---|
| Description | Choose the active template for an event and render it |
| Actors | System; `ADMIN` for template maintenance |
| Workflow | Look up by `(event_type, channel, recipient_type)` and active flag → render placeholders from the payload → escape HTML |
| Validation | Unknown placeholder → render error, notification `FAILED`; missing required variable → `FAILED` with the variable name |
| Business rules | Templates are versioned by row; an edit creates a new version rather than mutating history. Rendering never evaluates arbitrary expressions |

### F-NOT-03 — Email delivery

| Aspect | Detail |
|---|---|
| Description | Send the rendered message through the provider |
| Actors | System |
| Workflow | Call the provider port → record `delivery_attempts` with attempt number, status and provider message ID → update notification status |
| Validation | Provider timeout 10 s `Proposed`; one attempt per invocation |
| Outcome | `SENT` with provider ID, or `FAILED` with an error |
| Failures | Transient (timeout, 5xx) → retry; permanent (invalid address, blocked) → final `FAILED` without retry |
| Business rules | Provider credentials come from configuration, never from the database. The provider is abstracted so it can be replaced (PD-27) |

### F-NOT-04 — Retry policy

| Aspect | Detail |
|---|---|
| Description | Retry transient failures a bounded number of times |
| Actors | System |
| Workflow | Attempt 1 immediately → attempts 2–5 at 1, 5, 30 and 120 minutes `Proposed` → after the last failure, mark `FAILED` and publish `NOTIFICATION_PERMANENTLY_FAILED` |
| Validation | Only transient errors are retried; a 4xx-style permanent rejection is not |
| Business rules | Each attempt is recorded separately. Retrying never creates a new notification row, so history stays linear |

### F-NOT-05 — Preferences

| Aspect | Detail |
|---|---|
| Description | Customers and sellers control non-essential email |
| Actors | Authenticated user (own preferences) |
| Workflow | `GET` returns effective preferences; `PUT` updates them |
| Validation | Transactional email cannot be disabled; only marketing and optional updates can |
| Outcome | `200` |
| Business rules | Order, payment, refund, security and account messages are transactional and always sent. Marketing requires explicit opt-in |

### F-NOT-06 — Notification history

| Aspect | Detail |
|---|---|
| Description | A user sees the messages sent to them |
| Actors | Authenticated user (own), `ADMIN` (search) |
| Workflow | Paginated list by date, type and status |
| Business rules | Bodies may contain order details; only the owner and admins can read them. No other user's notifications are reachable |

### F-NOT-07 — Admin template management and resend

| Aspect | Detail |
|---|---|
| Description | Admins maintain templates and resend a failed notification |
| Actors | `ADMIN`, `SUPER_ADMIN` |
| Workflow | Template CRUD with versioning; resend creates a new attempt on the same notification or a new notification for the same event `Proposed`: a new notification row with a `resend_of` reference |
| Validation | Subject ≤ 200 characters; body ≤ 20,000; placeholder names must exist in the documented event payload |
| Business rules | Resend is audited with actor. Editing a template never alters already-sent messages |

### F-NOT-08 — Essential-message guarantee

| Aspect | Detail |
|---|---|
| Description | Transactional messages bypass preferences and are retried more aggressively |
| Business rules | Security (password reset, lockout), order, payment, refund and settlement messages are essential. Marketing and review prompts are not. Which messages are essential is confirmed in PD-29 |

## 3. Internal module structure

```text
src/main/java/com/slicko/notification/
├── NotificationServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, MailProperties, SchedulingConfig, OpenApiConfig)
├── controller/
│   ├── NotificationController.java
│   ├── PreferenceController.java
│   └── admin/NotificationAdminController.java
├── dto/
│   ├── request/  (PreferencesRequest, TemplateRequest, ResendRequest)
│   └── response/ (NotificationResponse, PreferenceResponse, TemplateResponse)
├── entity/       (NotificationTemplate, Notification, DeliveryAttempt, NotificationPreference)
├── enums/        (NotificationStatus, Channel, RecipientType, AttemptStatus, SkipReason)
├── exception/    (GlobalExceptionHandler, TemplateRenderException, ErrorCode)
├── mapper/       (NotificationMapper, TemplateMapper)
├── repository/   (TemplateRepository, NotificationRepository, DeliveryAttemptRepository, PreferenceRepository)
├── service/
│   ├── EventNotificationService.java
│   ├── TemplateResolver.java
│   ├── TemplateRenderer.java
│   ├── NotificationSender.java        (port)
│   ├── DeliveryService.java
│   ├── RetryScheduler.java
│   ├── PreferenceService.java
│   └── NotificationQueryService.java
├── provider/
│   └── SmtpNotificationSender.java    (default adapter, swappable)
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/NotificationEventPublisher.java
│   └── consumer/ (IdentityEventListener, SellerEventListener, CatalogEventListener,
│                  OrderEventListener, PaymentEventListener, ShippingEventListener,
│                  CommissionEventListener, InventoryEventListener)
└── util/         (PlaceholderParser, HtmlEscaper, EmailValidator, MaskingUtils)
```

## 4. Database design

Database: `notification_db`. Four domain tables plus standard technical tables.

### 4.1 `notification_templates`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| template_code | VARCHAR(64) | — | — | No | — | `UNIQUE` | Stable code, e.g. `ORDER_CONFIRMED_CUSTOMER` |
| event_type | VARCHAR(64) | — | — | No | — | indexed | Event it serves |
| channel | VARCHAR(12) | — | — | No | `'EMAIL'` | `CHECK (channel IN ('EMAIL'))` | Channel |
| recipient_type | VARCHAR(12) | — | — | No | — | `CHECK (recipient_type IN ('CUSTOMER','SELLER','ADMIN','SUPPORT'))` | Audience |
| subject_template | VARCHAR(200) | — | — | No | — | — | Subject with placeholders |
| body_template | TEXT | — | — | No | — | — | Body with placeholders |
| locale | VARCHAR(10) | — | — | No | `'en-IN'` | — | Locale |
| version | INT | — | — | No | `1` | `CHECK (version >= 1)` | Template version |
| is_active | BOOLEAN | — | — | No | `true` | — | Selection flag |
| description | VARCHAR(255) | — | — | Yes | NULL | — | Purpose |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Partial unique so exactly one active template exists per event, channel, audience and locale:

```sql
CREATE UNIQUE INDEX uq_templates_active
  ON notification_templates (event_type, channel, recipient_type, locale)
  WHERE is_active;
```

### 4.2 `notifications`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| event_id | UUID | — | — | No | — | indexed | Causing event |
| event_type | VARCHAR(64) | — | — | No | — | — | Event name |
| template_code | VARCHAR(64) | — | — | Yes | NULL | — | Template used |
| recipient_type | VARCHAR(12) | — | — | No | — | — | Audience |
| recipient_auth_user_id | UUID | — | — | Yes | NULL | indexed | Recipient identity |
| recipient_email | VARCHAR(320) | — | — | No | — | — | Delivery address |
| channel | VARCHAR(12) | — | — | No | `'EMAIL'` | `CHECK (channel IN ('EMAIL'))` | Channel |
| status | VARCHAR(12) | — | — | No | `'PENDING'` | `CHECK (status IN ('PENDING','SENT','FAILED','SKIPPED'))` | State |
| skip_reason | VARCHAR(40) | — | — | Yes | NULL | — | `TEMPLATE_NOT_FOUND`, `PREFERENCE_OFF`, `INVALID_RECIPIENT` |
| dedupe_key | VARCHAR(160) | — | — | No | — | `UNIQUE` | `eventId:recipient:templateCode` |
| subject_rendered | VARCHAR(200) | — | — | Yes | NULL | — | Rendered subject |
| body_rendered | TEXT | — | — | Yes | NULL | — | Rendered body |
| payload | JSONB | — | — | Yes | NULL | — | Event data used for rendering |
| resend_of | UUID | — | — | Yes | NULL | — | Original notification |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| sent_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Successful send |

Indexes: `uq_notifications_dedupe`, `ix_notifications_recipient (recipient_auth_user_id, created_at DESC)`, `ix_notifications_status (status, created_at)`, `ix_notifications_event (event_id)`.

### 4.3 `delivery_attempts`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| notification_id | BIGINT | — | `notifications.id` | No | — | `ON DELETE CASCADE` | Notification |
| attempt_number | INT | — | — | No | — | `CHECK (attempt_number >= 1)` | 1-based |
| provider | VARCHAR(40) | — | — | No | — | — | Provider name |
| provider_message_id | VARCHAR(120) | — | — | Yes | NULL | — | Provider reference |
| status | VARCHAR(10) | — | — | No | — | `CHECK (status IN ('SUCCESS','FAILURE'))` | Result |
| error_code | VARCHAR(64) | — | — | Yes | NULL | — | Provider or internal code |
| error_message | VARCHAR(500) | — | — | Yes | NULL | — | Diagnostic |
| duration_ms | INT | — | — | Yes | NULL | `CHECK (duration_ms IS NULL OR duration_ms >= 0)` | Timing |
| attempted_at | TIMESTAMPTZ | — | — | No | `now()` | — | When |

Unique: `uq_delivery_attempts_number UNIQUE (notification_id, attempt_number)`.

### 4.4 `notification_preferences`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| auth_user_id | UUID | — | — | No | — | `UNIQUE` | Owner |
| email_transactional | BOOLEAN | — | — | No | `true` | `CHECK (email_transactional)` | Cannot be disabled in the MVP |
| email_marketing | BOOLEAN | — | — | No | `false` | — | Opt-in |
| order_updates | BOOLEAN | — | — | No | `true` | — | Non-essential order updates |
| product_updates | BOOLEAN | — | — | No | `true` | — | Catalogue and seller updates |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

### 4.5 Business validations

1. One notification per event, recipient and template (`dedupe_key`).
2. Attempt numbers are sequential and unique per notification.
3. Exactly one active template per event, channel, audience and locale.
4. Transactional email cannot be switched off.
5. Rendered content is stored so a message can be evidenced later; payloads contain no secrets.

## 5. Entity relationship diagram

```mermaid
erDiagram
    NOTIFICATION_TEMPLATES ||--o{ NOTIFICATIONS : "renders"
    NOTIFICATIONS ||--o{ DELIVERY_ATTEMPTS : "attempted by"

    NOTIFICATION_TEMPLATES {
        bigint id PK
        varchar template_code UK
        varchar event_type
        varchar channel
        varchar recipient_type
        int version
        boolean is_active
    }
    NOTIFICATIONS {
        bigint id PK
        uuid public_id UK
        uuid event_id
        varchar template_code
        varchar recipient_email
        varchar status
        varchar dedupe_key UK
    }
    DELIVERY_ATTEMPTS {
        bigint id PK
        bigint notification_id FK
        int attempt_number
        varchar status
        varchar provider_message_id
    }
    NOTIFICATION_PREFERENCES {
        bigint id PK
        uuid auth_user_id UK
        boolean email_transactional
        boolean email_marketing
    }
```

`notification_preferences` is keyed by `auth_user_id` with no foreign key to another database; it is read only within this service.

## 6. API documentation

Base path `/api/v1`. Endpoint count: **8** (3 user-facing, 5 admin).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/notifications` | Own notification history | Yes | Owner |
| 2 | GET | `/notifications/{notificationId}` | One notification | Yes | Owner, `ADMIN` |
| 3 | GET | `/notification-preferences` | Read preferences | Yes | Owner |
| 4 | PUT | `/notification-preferences` | Update preferences | Yes | Owner |
| 5 | GET | `/admin/notifications` | Search all notifications | Yes | `order.read.all` |
| 6 | GET | `/admin/notification-templates` | List templates | Yes | `SUPER_ADMIN` |
| 7 | PUT | `/admin/notification-templates/{templateCode}` | Update or version a template | Yes | `SUPER_ADMIN` |
| 8 | POST | `/admin/notifications/{notificationId}/resend` | Resend a failed message | Yes | `SUPER_ADMIN` |

### 6.2 Notification history

`GET /api/v1/notifications?page=0&size=20&type=ORDER_CONFIRMED`

```json
{
  "data": [
    {
      "notificationId": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
      "eventType": "ORDER_CONFIRMED",
      "templateCode": "ORDER_CONFIRMED_CUSTOMER",
      "subject": "Your Slicko order ORD-2026-000123 is confirmed",
      "status": "SENT",
      "sentAt": "2026-12-08T10:01:20Z",
      "createdAt": "2026-12-08T10:01:14Z"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

### 6.3 Preferences

`PUT /api/v1/notification-preferences`

```json
{ "emailMarketing": false, "orderUpdates": true, "productUpdates": true }
```

`200 OK`

```json
{
  "data": {
    "emailTransactional": true,
    "emailMarketing": false,
    "orderUpdates": true,
    "productUpdates": true
  }
}
```

`emailTransactional` is always `true`; a request attempting to set it to `false` returns `422 TRANSACTIONAL_EMAIL_REQUIRED`.

### 6.4 Template update

`PUT /api/v1/admin/notification-templates/ORDER_CONFIRMED_CUSTOMER`

```json
{
  "subjectTemplate": "Your Slicko order {{orderNumber}} is confirmed",
  "bodyTemplate": "Hello {{customerFirstName}},\n\nWe have received your payment of {{amountFormatted}} for order {{orderNumber}}.\n\nThank you,\nSlicko",
  "activate": true
}
```

`200 OK` with the new `version`. Placeholders must be documented for that event; an unknown placeholder returns `422 UNKNOWN_PLACEHOLDER`.

### 6.5 Resend

`POST /api/v1/admin/notifications/{notificationId}/resend`

```json
{ "reason": "Provider outage at original send time" }
```

`201 Created` with a new notification that references `resendOf` and reuses the original payload.

### 6.6 Validation rules

| Field | Rule |
|---|---|
| `subjectTemplate` | 1–200 characters |
| `bodyTemplate` | 1–20,000 characters |
| Placeholders | `{{name}}` syntax, name must exist in the event contract |
| Pagination | Zero-based; `size ≤ 100` |
| `type` filter | Must be a known event type |

## 7. Kafka events

### 7.1 Consumed

This service consumes every business topic. Consumer group `notification-service`.

| Topic | Event | Notification produced |
|---|---|---|
| `slicko.auth.user.v1` | `USER_REGISTERED` | Verify email (customer) |
| | `USER_EMAIL_VERIFIED` | Welcome (customer) |
| | `PASSWORD_RESET_COMPLETED` | Password changed (customer) |
| | `ACCOUNT_LOCKED` | Account locked (customer) |
| | `USER_ROLE_CHANGED` | Security notice (affected user) |
| `slicko.seller.seller.v1` | `SELLER_APPLICATION_SUBMITTED` | Application received (applicant), review queue (admin) |
| | `SELLER_APPROVED` | Approved (seller) |
| | `SELLER_REJECTED` | Rejected with reason (applicant) |
| | `SELLER_SUSPENDED` | Suspended (seller) |
| | `SELLER_REINSTATED` | Reinstated (seller) |
| `slicko.catalog.product.v1` | `PRODUCT_APPROVED` | Product live (seller) |
| | `PRODUCT_REJECTED` | Product rejected with reason (seller) |
| `slicko.inventory.inventory.v1` | `LOW_STOCK_THRESHOLD_REACHED` | Low stock alert (seller) |
| `slicko.order.order.v1` | `ORDER_CREATED` | Order received (customer) |
| | `ORDER_CONFIRMED` | Order confirmed (customer) |
| | `SELLER_ORDER_CONFIRMED` | New order to fulfil (seller) |
| | `SELLER_ORDER_STATUS_CHANGED` | Status update (customer) |
| | `ORDER_PARTIALLY_FULFILLED` | Partial dispatch (customer) |
| | `ORDER_COMPLETED` | Delivered (customer) |
| | `ORDER_CANCELLED` | Cancelled (customer, seller) |
| | `ORDER_REFUND_PENDING` | Refund initiated (customer) |
| | `ORDER_REFUNDED` | Refund completed (customer, seller) |
| `slicko.payment.payment.v1` | `PAYMENT_SUCCESSFUL` | Payment receipt (customer) |
| | `PAYMENT_FAILED` | Payment failed (customer) |
| | `REFUND_COMPLETED` | Refund processed (customer) |
| | `REFUND_FAILED` | Refund delayed (customer, admin) |
| `slicko.shipping.shipment.v1` | `SHIPMENT_CREATED` | Shipment prepared (customer) |
| | `ORDER_SHIPPED` | Dispatched with tracking (customer) |
| | `ORDER_DELIVERED` | Delivered (customer) |
| | `SHIPMENT_DELIVERY_FAILED` | Delivery attempt failed (customer) |
| `slicko.commission.commission.v1` | `COMMISSION_CALCULATED` | Earnings recorded (seller) |
| | `COMMISSION_ADJUSTED` | Earnings adjusted (seller) |
| | `SETTLEMENT_CREATED` | Settlement prepared (seller) |
| | `SETTLEMENT_PAID` | Settlement paid (seller) |

### 7.2 Produced

Topic `slicko.notification.notification.v1`.

| Event | Trigger | Payload |
|---|---|---|
| `NOTIFICATION_PERMANENTLY_FAILED` | All retries exhausted | `notificationId, eventId, eventType, recipientType, templateCode, attempts, lastError` |

This event lets operations alerting pick up undeliverable messages without polling the database.

### 7.3 Idempotency

`dedupe_key = eventId + ':' + recipientEmail + ':' + templateCode` with a unique constraint. A duplicate event delivery, a rebalance replay or a manual replay of the topic all resolve to the same row and produce no second email. `processed_events` also records the consumer group's handling of each event.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Inbound | Every business service | Events | Notification triggers | Retry then DLT |
| Outbound | Email provider | HTTPS/SMTP through the provider port | Delivery | Bounded retry, then failure event |
| Inbound | Customer, seller, admin portals | History and preferences | Transparency and control | UI error |
| Outbound | Operations alerting | `NOTIFICATION_PERMANENTLY_FAILED` | Visibility | Retried |

Notification makes **no synchronous calls** to business services. If an event payload lacks data a template needs, the correct fix is the event contract, not a runtime lookup.

## 9. Security

| Concern | Rule |
|---|---|
| Recipient privacy | A user sees only their own notifications; admin search is permissioned and audited |
| Template injection | Rendered values are HTML-escaped; templates are admin-authored only |
| Secrets | Provider credentials in configuration only |
| Personal data | Emails are masked in logs; bodies are stored but not logged |
| Preferences | Transactional email cannot be disabled |
| Resend abuse | Resend is restricted and audited |
| Link safety | Templates may contain only platform-owned or explicitly allowlisted URLs `Proposed` |

## 10. Business workflows and state transitions

### 10.1 Notification state model

```mermaid
stateDiagram-v2
    [*] --> PENDING: event consumed
    PENDING --> SENT: provider accepted
    PENDING --> FAILED: attempt failed and retries exhausted
    PENDING --> SKIPPED: template missing / preference off / invalid recipient
    FAILED --> PENDING: admin resend (new notification)
    SENT --> [*]
    SKIPPED --> [*]
```

### 10.2 Event to email

```mermaid
sequenceDiagram
    autonumber
    participant S as Producing service
    participant K as Kafka
    participant N as Notification
    participant D as notification_db
    participant P as Email provider
    S->>K: ORDER_CONFIRMED
    K->>N: deliver
    N->>D: insert processed_events
    N->>D: insert notifications (dedupe_key unique, PENDING)
    N->>D: resolve template + render
    N->>P: send
    P-->>N: accepted + message id
    N->>D: delivery_attempt SUCCESS, notification SENT
    Note over N: duplicate delivery hits dedupe_key and sends nothing
```

### 10.3 Retry and failure

```mermaid
flowchart TD
    A["Send attempt"] --> B{"result"}
    B -- success --> C["SENT"]
    B -- "transient error" --> D{"attempt < 5?"}
    D -- Yes --> E["schedule retry (1m, 5m, 30m, 120m)"]
    E --> A
    D -- No --> F["FAILED + NOTIFICATION_PERMANENTLY_FAILED"]
    B -- "permanent rejection" --> F
    F --> G["admin resend creates a new notification"]
```

### 10.4 Failure handling

| Scenario | Behaviour |
|---|---|
| Template missing | Notification `SKIPPED`, alert; no retry, because retrying will not create a template |
| Recipient opted out of a non-essential message | `SKIPPED` with `PREFERENCE_OFF` |
| Provider outage | Retries with backoff; business flow unaffected |
| Malformed event payload | Notification `FAILED` with the missing field named; event goes to DLT after retries |
| Duplicate event | No second notification |
| Notification database unavailable | Consumer does not commit the offset; the event is redelivered later |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Placeholder parsing and escaping; template selection; preference resolution; dedupe key construction |
| Service | Event → notification → send; duplicate event → one row; missing template → skipped; transient failure → retry; exhaustion → failure event |
| Controller | All 8 endpoints; ownership; admin permissions; preference restrictions |
| Repository | Unique dedupe key; unique attempt number; one active template per event/audience |
| Integration | Flyway from empty; provider stub success and failure; retry scheduling |
| Kafka | Every consumed event type produces the expected template; duplicate delivery sends once; DLT on malformed payload |
| Security | A user cannot read another user's notifications; template editing requires `SUPER_ADMIN`; HTML in a payload is escaped |
| Negative | Transactional opt-out rejected; unknown placeholder; invalid email; resend of a `SENT` notification |

