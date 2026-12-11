# 19 — Defect Reporting Guide

File one defect per distinct problem. A defect report must let a developer reproduce the issue
without asking you questions. Use text only. Do not paste tokens, passwords or secrets.

## Defect template

```text
Title: [SERVICE] Short symptom + endpoint
Test case ID: CART-API-002 (link to the service file)
Severity: Critical / High / Medium / Low
Environment: local Docker stack | direct service | gateway
Date/time: 2026-12-11 10:30 IST
Account role used: CUSTOMER (never write the password or token)

Preconditions:
- ...

Steps:
1. ...
2. ...

Request:
Method + URL (direct port or gateway 8080)
Headers (names only; token shown as "Bearer ***")
Body (exact JSON sent)

Actual result:
HTTP status + code + message (paste the error envelope, remove correlationId safety concerns are fine to keep)
Relevant response fields

Expected result:
HTTP status + response per the testing guide / DTO

Database verification:
Query run (local only) + actual rows

Logs:
Service log lines around the time (correlationId helps) — paste text, remove secrets

Attachments: none required (text-based guide). If you add screenshots, remove tokens first.
```

## Severity guide

| Severity | Meaning | Examples |
|---|---|---|
| Critical | Core flow broken or data loss/security hole | Checkout 500s; customer sees another customer's order; internal endpoint open without token; payment captured but order not confirmed |
| High | Major function broken with no workaround | Approve seller fails; stock not reserved at checkout; refund never processed |
| Medium | Function broken with a workaround | Wrong error code (422 instead of 409); stale price not detected |
| Low | Cosmetic or minor mismatch | Message wording differs from guide; pagination meta off by one |

## Rules

1. **Reproduce first.** Run the steps twice. If it passes the second time, say so (flaky) with both results.
2. **One defect = one problem.** "Wrong status and wrong message" in one endpoint is one defect. Two endpoints failing the same way may be one defect — list all affected test case IDs.
3. **Separate environment faults from product faults.** Eureka lag ~30s after restart, order Swagger off by default, missing `.env` values and stub-mode prerequisites are environment issues. Record them in the test report, not as product defects — unless the product misleads (for example a 500 instead of a clear config error; then file it and say "local config" in preconditions).
4. **Never mark PASS to close a defect.** Link the retest: same test case ID, new run, result.
5. **Include the gateway/direct split.** State whether direct, gateway, or both fail. "Direct 200, gateway 503" points at routing; "both 409" points at the service.
6. **Record actual codes.** Write the real `code` and status you saw (for example `409 INSUFFICIENT_STOCK`), not the expected one.
7. **No secrets.** Replace tokens with `***`, passwords with `<password>`, Razorpay secrets with `<secret>`. Correlation IDs are safe and useful.
8. **Known gaps are not new defects.** Link the known-limitation note instead (cart inventory client shape, placeholder health stubs, no coupon API, stub-only local payments). File a new defect only if the behavior is worse than documented.

## Triage checklist (for the receiver)

- [ ] Test case ID present and path/method match the guide.
- [ ] Actual vs expected clearly differ.
- [ ] Role/token setup is reproducible from the guide's test data steps.
- [ ] DB evidence or log excerpt attached (local runs).
- [ ] Severity fits the guide above.
