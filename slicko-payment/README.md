# slicko-payment — Payment Management

| | |
|---|---|
| Port | 8088 |
| Database | `payment_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.payment` |
| Compose service | `payment-service` |
| Depends on | Order (payment context), Razorpay, Kafka |
| Documentation | [payment-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/payment-service.md) |

**Purpose:** platform payment state — gateway orders, server-side verification, signed webhooks and refunds. The platform collects the customer payment; **Cash on Delivery does not exist** anywhere in this service.

## Responsibilities

- Create the provider order for a checkout
- Verify payment on the server, never in the browser
- Ingest signed webhooks with signature verification and deduplication
- Verify the order owner and amount against Order before creating a gateway order
- Track payment/refund attempts and persist domain events through a transactional outbox
- Initiate bounded full or partial refunds, retry failed gateway calls, and prevent over-refund
- Expire abandoned payments and consume order cancellation/refund lifecycle events

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8088` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `ORDER_SERVICE_URL` | `http://localhost:8089` | Order payment-context endpoint |
| `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` | — | Provider credentials (secret store, never committed) |
| `RAZORPAY_WEBHOOK_SECRET` | — | Webhook signature secret |
| `PAYMENT_INTERNAL_TOKEN` | — | Shared secret required for Order-to-Payment internal calls; configure in both services |
| `PAYMENT_KAFKA_TOPIC` | `slicko.payment.payment.v1` | Payment event topic |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): the original `V1` baseline plus the forward-only `V2` payment ownership, idempotency, expiry, refund retry, and query fields.

Internal checkout creation requires a valid customer JWT, matching `customerAuthUserId`, an `Idempotency-Key`, `X-Caller-Service: order-service`, and the shared internal token. It fetches the authoritative payable amount and owner from Order. Customer status reads and verification are owner-checked; admin reads/refunds require the documented permissions. Configure all gateway and internal-service secrets through a secret manager in production. The API does not accept or implement COD.

Implemented HTTP routes:

| Method | Route | Access |
|---|---|---|
| `POST` | `/internal/v1/payments` | Order service |
| `GET` | `/internal/v1/payments/{paymentId}` | Order/Commission service |
| `GET` | `/internal/v1/payments/by-order/{orderId}` | Order/Commission service |
| `POST` | `/internal/v1/payments/{paymentId}/refunds` | Order service |
| `GET` | `/api/v1/payments/{paymentId}` | Owner or ADMIN |
| `POST` | `/api/v1/payments/{paymentId}/verify` | Owner |
| `POST` | `/api/v1/webhooks/razorpay` | Razorpay HMAC signature |
| `GET` | `/api/v1/admin/payments` | `order.read.all` |
| `GET` | `/api/v1/admin/refunds` | `refund.approve` |
| `POST` | `/api/v1/admin/payments/{paymentId}/refunds` | `refund.approve` |

## Kafka

**Produces:** `PAYMENT_INITIATED`, `PAYMENT_SUCCESSFUL`, `PAYMENT_FAILED`, `PAYMENT_EXPIRED`, `REFUND_INITIATED`, `REFUND_COMPLETED`, `REFUND_FAILED`

**Consumes:** `ORDER_CANCELLED`, `ORDER_REFUND_PENDING`

## Build and run

```bash
mvn -pl slicko-payment -am clean package
mvn -pl slicko-payment spring-boot:run
java -jar slicko-payment/target/*.jar
docker compose --profile kafka --profile core up -d payment-service
```

Tests: `mvn -pl slicko-payment -am test`

## Operational notes

- Razorpay webhook payloads are signature-checked against the exact raw request bytes, persisted before acknowledgement, redacted, and processed asynchronously. Failed-signature deliveries return `400`; valid duplicates are idempotent.
- Payment/refund state changes and Kafka outbox records commit atomically. The outbox relay is at-least-once; consumers must deduplicate by `eventId`.
- Refund requests reserve their balance before the gateway call and reuse the same idempotency key for up to five attempts. A refund returned as `pending` remains `INITIATED` until Razorpay's webhook resolves it.
- Captured payments without an `ORDER_CONFIRMED` event after five minutes create durable open reconciliation cases and emit operational error logs.
- The service depends on PostgreSQL, Kafka, a reachable Order service, JWT JWKS, and live Razorpay credentials/webhook configuration. Production rollout still requires external secret provisioning, broker/topic provisioning, monitoring/alerting, and integration tests against the deployed infrastructure.
