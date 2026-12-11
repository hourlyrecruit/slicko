# OpenAPI / Swagger

Each service serves its own OpenAPI document when `SWAGGER_ENABLED=true`:

| Service | JSON | UI |
|---|---|---|
| auth | `http://localhost:8081/v3/api-docs` | `http://localhost:8081/swagger-ui/index.html` |
| user | `http://localhost:8082/v3/api-docs` | `http://localhost:8082/swagger-ui/index.html` |
| seller | `http://localhost:8083/v3/api-docs` | `http://localhost:8083/swagger-ui/index.html` |
| catalog | `http://localhost:8084/v3/api-docs` | `http://localhost:8084/swagger-ui/index.html` |
| inventory | `http://localhost:8085/v3/api-docs` | `http://localhost:8085/swagger-ui/index.html` |
| cart | `http://localhost:8086/v3/api-docs` | `http://localhost:8086/swagger-ui/index.html` |
| order | `http://localhost:8087/v3/api-docs` | `http://localhost:8087/swagger-ui/index.html` |
| payment | `http://localhost:8088/v3/api-docs` | `http://localhost:8088/swagger-ui/index.html` |
| commission | `http://localhost:8089/v3/api-docs` | `http://localhost:8089/swagger-ui/index.html` |
| shipping | `http://localhost:8090/v3/api-docs` | `http://localhost:8090/swagger-ui/index.html` |
| notification | `http://localhost:8091/v3/api-docs` | `http://localhost:8091/swagger-ui/index.html` |

The gateway does not serve a combined document. `SWAGGER_ENABLED` defaults to `true` for most
services and `false` for order (see each `application.yml`).

## Collect the documents

Run this from the repository root while the services are up:

```bash
bash docs/slicko/frontend-api/openapi/collect.sh
```

It writes `auth.json`, `user.json`, ... into this folder. Do not commit generated JSON unless
the team wants that snapshot.

## Limitations

- Inventory controllers do not use OpenAPI annotations and return raw DTOs. Its generated
  document is the least descriptive.
- Catalog seller-variant/image/attribute controllers return raw DTOs; the document does not show
  the shared envelope for them.
- Order uses its own `ApiResponse` record, so its `meta` differs from the common envelope
  (`correlationId` only).
- Roles and permissions are not modelled as OpenAPI security schemes; they are enforced in code.

Treat this folder plus the Markdown files in `../` as the handover source. Where they differ,
the Markdown was written from the controller code and takes precedence for the frontend.
