# slicko-inventory — Inventory Management

| | |
|---|---|
| Port | 8085 |
| Database | `inventory_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.inventory` |
| Compose service | `inventory-service` |
| Depends on | Catalog (SKU validity), Order (reservation lifecycle) |
| Documentation | [inventory-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/inventory-service.md) |

**Purpose:** stock quantity, reservations and movements. The only service that may change stock.

## Responsibilities

- Maintain stock per SKU with an append-only movement ledger
- Reserve stock atomically during checkout; never oversell
- Commit or release reservations on payment outcome and cancellation
- Expire abandoned reservations
- Report availability and low-stock signals

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8085` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** `INVENTORY_RESERVED`, `INVENTORY_REJECTED`, `INVENTORY_COMMITTED`, `INVENTORY_RELEASED`, `STOCK_ADJUSTED`, `LOW_STOCK_THRESHOLD_REACHED`

**Consumes:** `PRODUCT_ACTIVATED`, `PRODUCT_DEACTIVATED`, `ORDER_CANCELLED`

## Build and run

```bash
mvn -pl slicko-inventory -am clean package
mvn -pl slicko-inventory spring-boot:run
java -jar slicko-inventory/target/*.jar
docker compose --profile kafka --profile core up -d inventory-service
```

Tests: `mvn -pl slicko-inventory -am test`

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
