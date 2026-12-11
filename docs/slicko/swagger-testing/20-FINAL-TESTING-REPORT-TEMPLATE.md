# 20 — Final Testing Report Template

Copy this file for each test run. Fill every field. Use counts from the tracker
([18-API-TEST-RESULT-TRACKER](18-API-TEST-RESULT-TRACKER.md)). Do not mark anything PASS
unless you executed it in this run.

```text
Slicko Swagger API Testing — Final Report
Run date:
Tester:
Environment: local Docker stack (ports per 02-ENVIRONMENT-AND-SERVICE-SETUP.md)
Payment mode: stub | razorpay   (stub = local fake Razorpay; razorpay = real keys)
Gateway tested: yes/no    Direct services tested: yes/no
Code version / git commit:
```

## Totals

| Metric | Count |
|---|---|
| Total APIs identified | |
| APIs tested | |
| Passed | |
| Failed | |
| Blocked | |
| Not tested | |

`Blocked` means an environment or dependency problem stopped the test (for example Eureka down,
SMTP missing for mail-token flows, real Razorpay keys absent). Name the blocker per row.

## Service-wise readiness

| Service | Port | Endpoints | Passed | Failed | Blocked | Not tested | Readiness verdict |
|---|---|---|---|---|---|---|---|
| auth | 8081 | | | | | | READY / NOT READY / PARTIAL |
| user | 8082 | | | | | | |
| seller | 8083 | | | | | | |
| catalog | 8084 | | | | | | |
| inventory | 8085 | | | | | | |
| cart | 8086 | | | | | | |
| order | 8087 | | | | | | |
| payment | 8088 | | | | | | |
| commission | 8089 | | | | | | |
| shipping | 8090 | | | | | | |
| notification | 8091 | | | | | | |

Readiness rule: a service is READY only when its positive, negative and authorization cases pass
and no Critical/High defect is open for it. "Compiles" is never readiness.

## Critical defects

| Defect ID (your tracker) | Service | Test case | Summary | Status |
|---|---|---|---|---|
| | | | | Open / Fixed-retest-needed |

## Remaining dependencies and blockers

- Real Razorpay credentials (payment live path stays PENDING until supplied).
- SMTP for real mail delivery checks (DB token reads used locally instead).
- S3 config for document signed URLs.
- Kafka/Eureka/Redis health issues seen during the run.
- Known code gaps carried over (list from service files' Known limitations).

## Recommended next actions

1. Fix Critical/High defects and retest the same test case IDs in the tracker.
2. Supply Razorpay sandbox keys + webhook secret; run PAYMENT-API-003/004 in razorpay mode.
3. Run the full end-to-end workflows WF-1..WF-13 on a clean stack.
4. Complete gateway verification column for every row.
5. Update [`../frontend-api/REPORT.md`](../frontend-api/REPORT.md) traceability only from executed results.

## Sign-off

| Role | Name | Date | Verdict |
|---|---|---|---|
| Tester | | | |
| Backend lead | | | |

Notes: keep all statuses in the tracker (`NOT TESTED` until executed). Attach defect reports
per [19-DEFECT-REPORTING-GUIDE](19-DEFECT-REPORTING-GUIDE.md).
