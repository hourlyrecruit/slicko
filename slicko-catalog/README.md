# slicko-catalog — Product Catalog

| | |
|---|---|
| Port | 8084 |
| Database | `catalog_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.catalog` |
| Compose service | `catalog-service` |
| Depends on | Seller (eligibility), Inventory (availability read), object storage |
| Documentation | [catalog-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/catalog-service.md) |

**Purpose:** categories, brands, products, variants, images and moderation. Owns product content, never stock.

## Responsibilities

- Manage categories, brands and attributes
- Let approved sellers create, edit and submit products
- Admin moderation of submitted products
- Serve public browse, search, filter and detail
- Deactivate a suspended seller's products

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8084` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `S3_BUCKET_PRODUCT_IMAGES` | — | Object storage for product images |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** `PRODUCT_CREATED`, `PRODUCT_UPDATED`, `PRODUCT_SUBMITTED_FOR_REVIEW`, `PRODUCT_APPROVED`, `PRODUCT_REJECTED`, `PRODUCT_ACTIVATED`, `PRODUCT_DEACTIVATED`

**Consumes:** `SELLER_APPROVED`, `SELLER_SUSPENDED`, `SELLER_REINSTATED`, `SELLER_DEACTIVATED`

## Build and run

```bash
mvn -pl slicko-catalog -am clean package
mvn -pl slicko-catalog spring-boot:run
java -jar slicko-catalog/target/*.jar
docker compose --profile kafka --profile core up -d catalog-service
```

Tests: `mvn -pl slicko-catalog -am test`

## Note

This module was renamed from `slicko-product`. The package is `com.slicko.catalog`, the database is `catalog_db`, and it serves the `/api/v1/products`, `/api/v1/categories` and `/api/v1/brands` paths.

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
