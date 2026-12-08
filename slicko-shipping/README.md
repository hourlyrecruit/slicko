# slicko-shipping — Shipping & Delivery

| | |
|---|---|
| Port | 8090 |
| Database | `shipping_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.shipping` |
| Compose service | `shipping-service` |
| Depends on | Order (seller order facts), Seller (fulfilment mode) |
| Documentation | [shipping-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/shipping-service.md) |

**Purpose:** shipments and tracking for both fulfilment modes — `SELLER_FULFILLED` and `PLATFORM_ARRANGED`.

## Responsibilities

- Create shipments per seller order
- Enforce the seller's fulfilment mode on every action
- Record dispatch and tracking events idempotently
- Drive delivery and delivery-failure statuses
- Maintain serviceable pincodes

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8090` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): `shipments`, `shipment_tracking`, `delivery_status_history`, `serviceable_pincodes`, plus the technical tables.

## Kafka

**Produces:** `SHIPMENT_CREATED`, `ORDER_SHIPPED`, `ORDER_DELIVERED`, `SHIPMENT_DELIVERY_FAILED`

**Consumes:** `SELLER_ORDER_CONFIRMED`, `ORDER_CANCELLED`

## Build and run

```bash
mvn -pl slicko-shipping -am clean package
mvn -pl slicko-shipping spring-boot:run
java -jar slicko-shipping/target/*.jar
docker compose --profile kafka --profile core up -d shipping-service
```

Tests: `mvn -pl slicko-shipping -am test`

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
