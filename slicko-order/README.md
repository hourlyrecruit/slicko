# slicko-order — Order Management

| | |
|---|---|
| Port | 8087 |
| Database | `order_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.order` |
| Compose service | `order-service` |
| Depends on | Catalog, Seller, User, Auth, Inventory, Payment |
| Documentation | [order-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/order-service.md) |

**Purpose:** checkout orchestration and the order lifecycle. One parent order with one seller order per seller, each with its own fulfilment and commission.

## Responsibilities

- Create the parent order and seller orders from a validated cart
- Freeze product, price, address and shipping snapshots at checkout
- Run the reservation and payment saga with explicit compensation (no distributed transactions)
- Drive confirmation, partial fulfilment and completion
- Handle cancellation and return requests

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8087` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `slicko.services.catalog-url` | `http://localhost:8084` | Catalog service base URL |
| `slicko.services.payment-url` | `http://localhost:8088` | Payment service base URL |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): `orders`, `seller_orders`, `order_items`, status histories, request tables, `saga_state`, `idempotency_keys`, plus the technical tables.

## Kafka

**Produces:** `ORDER_CREATED`, `ORDER_CONFIRMED`, `SELLER_ORDER_CONFIRMED`, `SELLER_ORDER_STATUS_CHANGED`, `ORDER_PARTIALLY_FULFILLED`, `ORDER_COMPLETED`, `ORDER_CANCELLED`, `ORDER_REFUND_PENDING`, `ORDER_REFUNDED`

**Consumes:** `PAYMENT_SUCCESSFUL`, `PAYMENT_FAILED`, `PAYMENT_EXPIRED`, `REFUND_COMPLETED`, `INVENTORY_RESERVED`, `INVENTORY_REJECTED`, `ORDER_SHIPPED`, `ORDER_DELIVERED`, `SHIPMENT_DELIVERY_FAILED`

## Build and run

```bash
mvn -pl slicko-order -am clean package
mvn -pl slicko-order spring-boot:run
java -jar slicko-order/target/*.jar
docker compose --profile kafka --profile core up -d order-service
```

Tests: `mvn -pl slicko-order -am test`

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
