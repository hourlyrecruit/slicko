# slicko-gateway — API Gateway

| | |
|---|---|
| Port | 8080 (the only public port) |
| Database | none — the gateway owns no data |
| Base package | `com.slicko.gateway` |
| Compose service | `gateway` |
| Depends on | Redis (rate limiting), Auth (JWKS) |
| Documentation | [api-gateway.md](../docs/slicko/01-ARCHITECTURE/api-gateway.md) |

**Purpose:** the single entry point for the customer, seller and admin portals. This is **infrastructure, not a business microservice**, and is not counted among the eleven services.

## Responsibilities

- Route `/api/v1/**` to the owning service by path
- Validate the JWT signature, expiry, issuer and audience at the edge
- Apply coarse route authorisation (`/api/v1/admin/**` requires a staff role)
- Rate limit by caller, with Redis counters
- Create or propagate `X-Correlation-Id` and strip spoofed internal headers
- Normalise gateway failures into the standard error body
- Deny `/internal/**` and never route it

## Routing

Routes use **static upstream URLs** — the approved architecture has no service registry (PD-34). Every upstream is an environment variable:

| Route | Default upstream | Environment variable |
|---|---|---|
| auth | `http://localhost:8081` | `AUTH_SERVICE_URL` |
| user | `http://localhost:8082` | `USER_SERVICE_URL` |
| seller | `http://localhost:8083` | `SELLER_SERVICE_URL` |
| catalog | `http://localhost:8084` | `CATALOG_SERVICE_URL` |
| inventory | `http://localhost:8085` | `INVENTORY_SERVICE_URL` |
| cart | `http://localhost:8086` | `CART_SERVICE_URL` |
| order | `http://localhost:8087` | `ORDER_SERVICE_URL` |
| payment | `http://localhost:8088` | `PAYMENT_SERVICE_URL` |
| commission | `http://localhost:8089` | `COMMISSION_SERVICE_URL` |
| shipping | `http://localhost:8090` | `SHIPPING_SERVICE_URL` |
| notification | `http://localhost:8091` | `NOTIFICATION_SERVICE_URL` |

Route order matters: the notification preference path is declared before `/api/v1/users/**`, and shipping tracking (`/api/v1/orders/{id}/tracking`) before the order route.

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8080` | Public HTTP port |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Rate limiter store |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `*_SERVICE_URL` | see table above | Upstream service base URLs |

## Build and run

```bash
mvn -pl slicko-gateway -am clean package
mvn -pl slicko-gateway spring-boot:run
java -jar slicko-gateway/target/*.jar
docker compose --profile core up -d gateway
```

## Status

Routing, edge security, correlation, rate limiting, CORS allow-listing, blocked-path handling,
error normalisation and circuit-breaker fallback are in place.
The Swagger/OpenAPI aggregation remains to be configured when the Angular portals exist.
