# slicko-cart — Cart & Wishlist

| | |
|---|---|
| Port | 8086 |
| Database | `cart_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.cart` |
| Compose service | `cart-service` |
| Depends on | Catalog (product data), Inventory (availability hint) |
| Documentation | [cart-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/cart-service.md) |

**Purpose:** per-customer cart and wishlist. Prices and stock shown here are never authoritative; checkout revalidates everything.

## Responsibilities

- Add, merge, update and remove cart lines
- Enforce quantity and line limits
- Mark lines stale after product or seller events
- Validate the cart before checkout and report blocking lines
- Maintain the wishlist and move items to the cart

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8086` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** none — the cart publishes no events and has no outbox.

**Consumes:** `PRODUCT_UPDATED`, `PRODUCT_DEACTIVATED`, `SELLER_SUSPENDED`

## Build and run

```bash
mvn -pl slicko-cart -am clean package
mvn -pl slicko-cart spring-boot:run
java -jar slicko-cart/target/*.jar
docker compose --profile kafka --profile core up -d cart-service
```

Tests: `mvn -pl slicko-cart -am test`

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
