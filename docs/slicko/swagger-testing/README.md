# Slicko Swagger API Testing Guide

This guide tells you how to test every customer-facing Slicko API with Swagger UI.
It covers the 11 business services. Every endpoint, field, role and port in this guide
comes from the actual source code. If something is not in the code, this guide marks it
**NOT IMPLEMENTED** or **PENDING**.

This guide does not replace the API contract. The contract lives in
[`../frontend-api/`](../frontend-api/README.md). This guide tells you how to test it.

## Who this guide is for

- Backend developers who need to prove an endpoint works.
- QA engineers who need repeatable test steps.
- Frontend developers who need to see real requests and responses.

## How to use this guide

1. Read [01-TESTING-PREREQUISITES](01-TESTING-PREREQUISITES.md) once. It lists the software you need.
2. Read [02-ENVIRONMENT-AND-SERVICE-SETUP](02-ENVIRONMENT-AND-SERVICE-SETUP.md). It starts the local stack.
3. Read [03-SWAGGER-UI-ACCESS](03-SWAGGER-UI-ACCESS.md). It explains the Swagger UI screens.
4. Read [04-AUTHENTICATION-AND-AUTHORIZATION](04-AUTHENTICATION-AND-AUTHORIZATION.md). It explains login, tokens, roles and permissions.
5. Read [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md). It creates the test accounts and data in the correct order.
6. Open the service file for the API under test (files 06 to 16). Each file gives one test case per endpoint.
7. Record results in [18-API-TEST-RESULT-TRACKER](18-API-TEST-RESULT-TRACKER.md). Status starts at `NOT TESTED`.
8. Report defects with [19-DEFECT-REPORTING-GUIDE](19-DEFECT-REPORTING-GUIDE.md).
9. Summarize the run with [20-FINAL-TESTING-REPORT-TEMPLATE](20-FINAL-TESTING-REPORT-TEMPLATE.md).

End-to-end workflows are in [17-END-TO-END-WORKFLOW-TESTING](17-END-TO-END-WORKFLOW-TESTING.md).

## Service map

| # | Service | Port | Swagger UI (direct) | OpenAPI JSON (direct) | Test file |
|---|---|---|---|---|---|
| 1 | auth | 8081 | `http://localhost:8081/swagger-ui/index.html` | `http://localhost:8081/v3/api-docs` | [06-AUTH-SERVICE-TESTING](06-AUTH-SERVICE-TESTING.md) |
| 2 | user | 8082 | `http://localhost:8082/swagger-ui/index.html` | `http://localhost:8082/v3/api-docs` | [07-USER-SERVICE-TESTING](07-USER-SERVICE-TESTING.md) |
| 3 | seller | 8083 | `http://localhost:8083/swagger-ui/index.html` | `http://localhost:8083/v3/api-docs` | [08-SELLER-SERVICE-TESTING](08-SELLER-SERVICE-TESTING.md) |
| 4 | catalog | 8084 | `http://localhost:8084/swagger-ui/index.html` | `http://localhost:8084/v3/api-docs` | [09-CATALOG-SERVICE-TESTING](09-CATALOG-SERVICE-TESTING.md) |
| 5 | inventory | 8085 | `http://localhost:8085/swagger-ui/index.html` | `http://localhost:8085/v3/api-docs` | [10-INVENTORY-SERVICE-TESTING](10-INVENTORY-SERVICE-TESTING.md) |
| 6 | cart | 8086 | `http://localhost:8086/swagger-ui/index.html` | `http://localhost:8086/v3/api-docs` | [11-CART-SERVICE-TESTING](11-CART-SERVICE-TESTING.md) |
| 7 | order | 8087 | `http://localhost:8087/swagger-ui/index.html` | `http://localhost:8087/v3/api-docs` | [12-ORDER-SERVICE-TESTING](12-ORDER-SERVICE-TESTING.md) |
| 8 | payment | 8088 | `http://localhost:8088/swagger-ui/index.html` | `http://localhost:8088/v3/api-docs` | [13-PAYMENT-SERVICE-TESTING](13-PAYMENT-SERVICE-TESTING.md) |
| 9 | commission | 8089 | `http://localhost:8089/swagger-ui/index.html` | `http://localhost:8089/v3/api-docs` | [14-COMMISSION-SERVICE-TESTING](14-COMMISSION-SERVICE-TESTING.md) |
| 10 | shipping | 8090 | `http://localhost:8090/swagger-ui/index.html` | `http://localhost:8090/v3/api-docs` | [15-SHIPPING-SERVICE-TESTING](15-SHIPPING-SERVICE-TESTING.md) |
| 11 | notification | 8091 | `http://localhost:8091/swagger-ui/index.html` | `http://localhost:8091/v3/api-docs` | [16-NOTIFICATION-SERVICE-TESTING](16-NOTIFICATION-SERVICE-TESTING.md) |

Infrastructure: Eureka server on port 8761, API Gateway on port 8080,
Postgres on host port 5433 (compose default port 5432, see `.env`), Kafka on 9092, Redis on 6379.

Two facts you must know before you test:

- **Order service Swagger is off by default.** `slicko-order/application.yml` sets
  `SWAGGER_ENABLED:false`. Start order with `SWAGGER_ENABLED=true` to get its Swagger UI.
- **The gateway has no Swagger UI and no combined OpenAPI document.** Test Swagger on the
  direct service URL. Test routing through the gateway separately with [03-SWAGGER-UI-ACCESS](03-SWAGGER-UI-ACCESS.md).

## Test case ID rule

Each endpoint has one ID: `<SERVICE>-API-001`, `<SERVICE>-API-002`, and so on.
Example: `CART-API-003` is the third cart test case. Use these IDs in the tracker
([18-API-TEST-RESULT-TRACKER](18-API-TEST-RESULT-TRACKER.md)) and in defect reports.

## Rules for this guide

- Sample values are samples. They are not secrets. Never paste a real token, password or
  secret into a defect report or a committed file.
- All tests in this guide run on a local stack only. Do not run them against production.
- Internal endpoints (`/internal/v1/...`) are not customer APIs. Service files list them
  separately so you can prove they stay closed to customers. Do not build frontend calls on them.
- A test case is `PASS` only after you ran it and saw the expected result. Until then it stays `NOT TESTED`.

## Related documents

- API contract (source of truth for shapes): [`../frontend-api/`](../frontend-api/README.md)
- Role and permission matrix: [`../frontend-api/13-ROLE-PERMISSION-MATRIX.md`](../frontend-api/13-ROLE-PERMISSION-MATRIX.md)
- API traceability (READY / NOT READY per API): [`../frontend-api/15-API-TRACEABILITY.md`](../frontend-api/15-API-TRACEABILITY.md)
