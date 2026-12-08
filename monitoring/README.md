# monitoring — local observability (optional)

Activated with the `monitoring` compose profile:

```bash
docker compose --profile kafka --profile core --profile monitoring up -d
```

| Component | URL | Purpose |
|---|---|---|
| Prometheus | http://localhost:9090 | Scrapes `/actuator/prometheus` from the gateway and all eleven services |
| Grafana | http://localhost:3000 | Dashboards over the Prometheus data source |
| Jaeger | http://localhost:16686 | Trace inspection (OTLP on 4317) |

`prometheus.yml` lists one scrape job per service. When a service is added or its port changes, update that file.

This is development tooling only: it is not a production monitoring design. The observability stack
(metrics, tracing, log aggregation, alerting) is an open decision recorded as PD-39 in
[pending-decisions.md](../docs/slicko/07-APPENDICES/pending-decisions.md).
