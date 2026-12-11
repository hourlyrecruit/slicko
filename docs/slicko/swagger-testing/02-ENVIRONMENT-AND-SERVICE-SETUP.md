# 02 — Environment and Service Setup

This file starts the stack and proves each service is up. Do these steps in order.

## Step 1: Prepare `.env`

1. Copy `.env.example` to `.env` in the repo root.
2. Set `INTERNAL_SERVICE_TOKEN` to one random value of 32+ characters (`openssl rand -hex 32`). Every service reads the same `.env`, so every service gets the same value.
3. For local payment tests set `PAYMENT_GATEWAY_MODE=stub`.
4. Leave Razorpay keys empty in stub mode. Stub mode needs no Razorpay keys.

## Step 2: Start the infrastructure

```bash
docker compose --profile kafka up -d
```

This starts Postgres, Redis, Kafka, the Kafka topic bootstrap and Eureka (Eureka is part of the base stack).
Wait until Postgres and Kafka are healthy:

```bash
docker compose ps
curl http://localhost:8761/actuator/health
```

## Step 3: Start the services you need

Option A — all services in Docker (full stack):

```bash
docker compose --profile kafka --profile core up -d --build
```

Option B — run services from the IDE or terminal (developers usually run infrastructure in Docker and one service from the IDE):

```bash
export JAVA_HOME="C:/Users/jiten/.jdks/temurin-25"
export PATH="$JAVA_HOME/bin:$PATH"
mvn -pl slicko-auth,slicko-user,slicko-seller,slicko-catalog,slicko-inventory,slicko-cart,slicko-order,slicko-payment,slicko-commission,slicko-shipping,slicko-notification,slicko-gateway spring-boot:run
```

Notes:

- Order Swagger is off by default. To test order in Swagger UI, start it with `SWAGGER_ENABLED=true`.
- For stub payments, start payment with `PAYMENT_GATEWAY_MODE=stub` in `.env` (or the environment).
- Right after a restart, a service may answer `503 "No servers available for service: slicko-..."` through
  the gateway for about 30 seconds until the Eureka cache refreshes. Wait and retry. This is discovery lag, not a defect.

## Step 4: Verify every service

Check health and Swagger availability per service before you test endpoints:

| Service | Port | Health URL | Swagger UI |
|---|---|---|---|
| Eureka | 8761 | `http://localhost:8761/actuator/health` | `http://localhost:8761/` (dashboard) |
| Gateway | 8080 | `http://localhost:8080/actuator/health` | none (see note below) |
| auth | 8081 | `http://localhost:8081/actuator/health` | `http://localhost:8081/swagger-ui/index.html` |
| user | 8082 | `http://localhost:8082/actuator/health` | `http://localhost:8082/swagger-ui/index.html` |
| seller | 8083 | `http://localhost:8083/swagger-ui/index.html` | `http://localhost:8083/swagger-ui/index.html` |
| catalog | 8084 | `http://localhost:8084/actuator/health` | `http://localhost:8084/swagger-ui/index.html` |
| inventory | 8085 | `http://localhost:8085/actuator/health` | `http://localhost:8085/swagger-ui/index.html` |
| cart | 8086 | `http://localhost:8086/actuator/health` | `http://localhost:8086/swagger-ui/index.html` |
| order | 8087 | `http://localhost:8087/actuator/health` | `http://localhost:8087/swagger-ui/index.html` (needs `SWAGGER_ENABLED=true`) |
| payment | 8088 | `http://localhost:8088/actuator/health` | `http://localhost:8088/swagger-ui/index.html` |
| commission | 8089 | `http://localhost:8089/actuator/health` | `http://localhost:8089/swagger-ui/index.html` |
| shipping | 8090 | `http://localhost:8090/actuator/health` | `http://localhost:8090/swagger-ui/index.html` |
| notification | 8091 | `http://localhost:8091/actuator/health` | `http://localhost:8091/swagger-ui/index.html` |

Open Eureka at `http://localhost:8761/` and confirm each started service appears with an `UP` status.
If a service is missing, check its log first: wrong JDK (must be 25), missing `.env` value, or port conflict.

## Direct service URL vs gateway URL

- **Direct:** `http://localhost:8084/api/v1/products` — calls the catalog service only. Use this for Swagger endpoint tests.
- **Gateway:** `http://localhost:8080/api/v1/products` — calls the gateway, which routes to catalog.
  Use this to prove routing, gateway auth and header stripping. The gateway has no Swagger UI.

Both paths must return the same business result. If direct works and gateway fails, the defect is in routing or gateway config. If both fail the same way, the defect is in the service.

## Gateway route map (from `slicko-gateway/application.yml`)

| Gateway route id | Path | Service |
|---|---|---|
| auth | `/api/v1/auth/**` | slicko-auth |
| auth-admin | `/api/v1/admin/roles/**`, `/api/v1/admin/permissions/**` | slicko-auth |
| notification | `/api/v1/notifications/**`, `/api/v1/notification-preferences` | slicko-notification |
| shipping-tracking | `/api/v1/orders/*/tracking` | slicko-shipping |
| shipping | `/api/v1/shipments/**` | slicko-shipping |
| sellers-admin | `/api/v1/admin/sellers/**` | slicko-seller |
| sellers | `/api/v1/sellers/**` | slicko-seller |
| catalog-admin | `/api/v1/admin/products/**`, `/api/v1/admin/categories/**`, `/api/v1/admin/brands/**` | slicko-catalog |
| catalog-seller | `/api/v1/seller/products/**` | slicko-catalog |
| catalog-public | `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | slicko-catalog |
| inventory | `/api/v1/inventory/**` | slicko-inventory |
| cart | `/api/v1/cart/**`, `/api/v1/wishlist/**` | slicko-cart |
| checkout | `/api/v1/checkout`, `/api/v1/checkout/**` | slicko-order |
| seller-orders | `/api/v1/seller-orders/**` | slicko-order |
| orders | `/api/v1/orders/**` | slicko-order |
| payments-webhook | `/api/v1/webhooks/razorpay` | slicko-payment |
| payments | `/api/v1/payments/**`, `/api/v1/admin/refunds/**` | slicko-payment |
| commissions | `/api/v1/commissions/**` | slicko-commission |
| settlements | `/api/v1/settlements/**` | slicko-commission |
| users | `/api/v1/users/**`, `/api/v1/admin/customers/**` | slicko-user |
| admin-orders | `/api/v1/admin/orders/**`, `/api/v1/admin/cancellation-requests/**`, `/api/v1/admin/return-requests/**` | slicko-order |
| admin-payments | `/api/v1/admin/payments/**`, `/api/v1/admin/payments` | slicko-payment |
| admin-commissions | `/api/v1/admin/commissions/**`, `/api/v1/admin/commission-rules/**`, `/api/v1/admin/commission-adjustments/**`, `/api/v1/admin/settlements/**` | slicko-commission |
| admin-shipping | `/api/v1/admin/shipments/**`, `/api/v1/admin/serviceable-pincodes/**` | slicko-shipping |
| admin-notifications | `/api/v1/admin/notifications/**`, `/api/v1/admin/notification-templates/**` | slicko-notification |
| admin-catalog-attributes | `/api/v1/admin/product-attributes/**` | slicko-catalog |

Paths with no gateway route return 404 from the gateway even if the service has the endpoint.
Example: commission dev endpoints `/api/v1/dev/events/**` have no gateway route. Test those direct only. These endpoints exist only under the `local` profile (see COMMISSION-API-005 in the commission guide); the stack does not start with that profile by default, so a request returns 404 until you start commission with `SPRING_PROFILES_ACTIVE=local`.

The profile is now passed through `docker-compose.yml` (`SPRING_PROFILES_ACTIVE: ${SPRING_PROFILES_ACTIVE:-}`). Set it only for local Swagger work, and only on the service that needs it.

## Common startup failures

| Symptom | Likely cause | Fix |
|---|---|---|
| Service exits immediately, class version error | Wrong JDK | Set `JAVA_HOME` to Temurin 25 and restart. |
| 401 on every `/internal/**` call | `INTERNAL_SERVICE_TOKEN` missing or shorter than 32 characters | Set the same 32+ character value in `.env` for every service and restart. |
| Swagger UI 404 on order | Order Swagger off by default | Start order with `SWAGGER_ENABLED=true`. |
| Gateway 503 `UPSTREAM_UNAVAILABLE` right after restart | Eureka cache lag (~30s) | Wait and retry. |
| Payment fails to create with empty Razorpay keys | Stub mode off | Set `PAYMENT_GATEWAY_MODE=stub` for local tests. |
| Port already in use | Another local process owns the port | Stop it or change `SERVER_PORT` for that service. |
