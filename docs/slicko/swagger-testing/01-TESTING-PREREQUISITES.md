# 01 — Testing Prerequisites

Read this file first. It lists what you need before you open any Swagger UI.

## Software you need on your machine

| Tool | Why you need it | How to check |
|---|---|---|
| JDK 25 (Temurin 25 in this project) | Runs every service. The default `java` on this machine may be an older version and will fail. | `java -version` must show 25 when `JAVA_HOME` points to the Temurin 25 folder. |
| Maven | Builds and starts services, runs tests. | `mvn -v` |
| Docker Desktop with Docker Compose v2 | Runs Postgres, Redis, Kafka, Eureka and optionally all services. | `docker compose version` |
| A modern browser (Chrome or Edge) | Swagger UI runs in the browser. | — |
| `curl` (comes with Git Bash on Windows) | Quick checks outside Swagger UI, for example health checks. | `curl --version` |
| Optional: psql or a database tool (for example DBeaver) | Database verification steps in each service file. | Connect to Postgres on host port 5433. |
| Optional: `openssl` | Generates the internal service token. Comes with Git Bash. | `openssl rand -hex 32` |

## Environment variables you must set

All services read a repo-root `.env` file. Copy `.env.example` to `.env` first.
Never commit `.env`. It is already in `.gitignore`.

| Variable | Required value | Notes |
|---|---|---|
| `INTERNAL_SERVICE_TOKEN` | Same random value (32+ characters) on every service. Generate with `openssl rand -hex 32`. | Service-to-service calls on `/internal/**` fail with 401 if this is missing or short. The local `.env` already has a generated value. |
| `SWAGGER_ENABLED` | `true` for local testing | Controls Swagger UI and the OpenAPI JSON per service. Order defaults to `false`; set `true` to test order in Swagger. |
| `PAYMENT_GATEWAY_MODE` | `stub` for local payment tests | `stub` = in-memory fake Razorpay (no real money, no Razorpay keys needed). `razorpay` = real client, needs Razorpay keys. Stub mode refuses to start under a `prod` or `production` profile. |

The other variables (`DB_USER`, `POSTGRES_PASSWORD`, `DB_HOST_PORT`, mail, S3, Razorpay keys)
come from `.env.example`. Do not invent values for Razorpay keys in shared documents.

## What "ready to test" means

You are ready when all of these are true:

1. `docker compose --profile kafka --profile core config` completes without error.
2. Eureka answers at `http://localhost:8761/` and lists the services you started.
3. Each service you test answers at `http://localhost:<port>/actuator/health` with status `UP`.
4. Swagger UI opens for that service (see [03-SWAGGER-UI-ACCESS](03-SWAGGER-UI-ACCESS.md)).
5. You can log in and get a token (see [04-AUTHENTICATION-AND-AUTHORIZATION](04-AUTHENTICATION-AND-AUTHORIZATION.md)).

If item 3 or 4 fails, stop and fix the environment first. Endpoint tests will only produce noise.

## Accounts you need before endpoint tests

Do not write endpoint tests with only one account. Most services separate customer, seller
and admin data. Prepare at least four accounts (full steps in [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md)):

| Account | Role | Used for |
|---|---|---|
| Customer A | `CUSTOMER` | Cart, checkout, orders, payments, addresses |
| Customer B | `CUSTOMER` | Ownership tests (must not see Customer A's data) |
| Seller | `SELLER` (approved) | Products, variants, stock, seller orders, shipments, earnings |
| Admin | `ADMIN` or `SUPER_ADMIN` with the needed permission | Approvals, moderation, refunds, settlements, templates |

Registration always creates a `CUSTOMER`. Seller and admin access come from role grants
after registration. See [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md) for the exact order.

## Sample data rules

- The sample UUIDs in this guide (for example `88888888-8888-4888-8888-888888888888`) are examples only.
  Replace them with IDs returned by your own test run.
- The sample SKUs (`STUB-SKU-RED` style) must match the SKU pattern `^[A-Z0-9][A-Z0-9-]{2,63}$`:
  3–64 characters, uppercase letters, digits and hyphens, starting with a letter or digit.
- Passwords in examples are local test passwords only. Use a strong local password and never reuse a real one.
- Never put a real access token, refresh token or secret in a defect report, a screenshot or this guide.

## Ports quick reference

Eureka 8761 · Gateway 8080 · auth 8081 · user 8082 · seller 8083 · catalog 8084 ·
inventory 8085 · cart 8086 · order 8087 · payment 8088 · commission 8089 ·
shipping 8090 · notification 8091 · Postgres host 5433 · Kafka 9092 · Redis 6379.
