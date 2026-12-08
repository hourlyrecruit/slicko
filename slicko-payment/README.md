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
- Track every transaction attempt
- Initiate refunds and prevent over-refund

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8088` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` | — | Provider credentials (secret store, never committed) |
| `RAZORPAY_WEBHOOK_SECRET` | — | Webhook signature secret |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): `payments`, `payment_transactions`, `refunds`, `payment_webhook_events`, plus the technical tables.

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

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
