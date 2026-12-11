# 19 — Final Test Report

Date: 2026-12-11
Scope: all 176 cases in `18-API-TEST-RESULT-TRACKER.md`, executed on the local Docker stack (direct service ports, payment stub mode `SPRING_PROFILES_ACTIVE=local` where the commission dev endpoints were needed).

## Result

| Outcome | Count |
|---|---|
| PASS | 175 |
| FAIL | 0 |
| NOT TESTED | 1 |
| Total | 176 Cases

Only executed rows were marked in the tracker. Prior rows and evidence were preserved.

### Resolved FAIL

SHIPPING-API-010 now passes. The guide expected 201 for an admin-created shipment for a `SELLER_FULFILLED` order. The API returns 403 `FULFILMENT_MODE_NOT_PERMITTED` because the seller must ship this type of order. The guide now states this expectation. The API behaviour was correct.

### NOT TESTED

| Case | Reason |
|---|---|
| SELLER-API-011 | Signed URL returns 422 `SIGNED_URL_UNAVAILABLE`; no object storage is configured locally. |

AUTH-API-008, AUTH-API-010, and NOTIFICATION-API-008 now pass with a local mail sink (Mailpit). AUTH-API-008: forgot 202, token read from Mailpit mail, reset 204, login with new password 200 and old password 401. AUTH-API-010: resend 204, token read from Mailpit mail, verify 200 verified, user ACTIVE with emailVerified true. NOTIFICATION-API-008: resend of a FAILED notification with a bad SMTP host recorded a FAILURE attempt (new row PENDING), then with Mailpit SMTP restored the same FAILED row resent to SENT with resendOf set and the mail present in the sink; missing reason returned 422 and unknown id returned 404.

## Code fixes made during testing

Phase 1 (root-cause fixes, with regression tests):

- Catalog: public endpoints now show only `ACTIVE` products; seller and admin keep access to inactive products (CATALOG-016, CATALOG-043).
- Catalog: seller-ownership check on variant creation (`SELLER_MISMATCH`).
- Order checkout: the address-service 404 now maps to `NOT_FOUND` (404), and a downstream inventory 404 maps to 422 `VALIDATION_FAILED` instead of 500 (ORDER-005).
- Common: a missing required header now returns 422 `VALIDATION_FAILED` instead of 500.
- Payment: the refund `Idempotency-Key` header is required in the controller and OpenAPI (PAYMENT-API-007).

Phase 2/3 fixes found while executing live tests:

- Commission `SellerClient` now sends the internal service token and the caller `slicko-commission`; this unblocked commission settlement flows that returned 401/403 → 503.
- Seller `application.yml`: `allowed-callers` now includes `slicko-commission` and `slicko-payment`.
- `docker-compose.yml`: `SPRING_PROFILES_ACTIVE` is passed through, so the commission dev endpoints (`/api/v1/dev/events/**`) work locally when the profile is set.
- Seller apply now accepts an inline GST certificate document (used by the seller test chain).

## Unit tests

All executed modules passed (common 8 tests, catalog 10, order 21, seller 9, commission 1; exit code 0). Nine new regression tests cover the Phase 1 fixes.

## Guide corrections

Guides 02, 04, 05, 07, 09, 12, 13, 15, and 16 were updated where execution proved them wrong or incomplete: the commission dev-endpoint profile requirement, the settlement four-eyes rule, second-admin setup, the USER-API-011 profile id, the CATALOG-016/043 product lifecycle, the ORDER-005 error table, the refund header requirement, the SHIPPING-API-010 fulfilment party rule, and local notification delivery behaviour.

## Cleanup

All test data created by the runs was removed in FK order: test settlements and items, earnings, commissions, adjustments, and rules; shipments, tracking, history, and the test pincode; notifications, attempts, and preferences; orders, payments, refunds, inventory, cart rows, products, variants, categories, brands, attributes, sellers, profiles, addresses, and the test auth users. Seeded reference data (roles, permissions, notification templates) was kept. No broad DELETE, TRUNCATE, or database reset was used.

## Readiness conclusion

The suite is ready to hand over as-is: 175 of 176 cases pass, there is no FAIL, and the 1 NOT TESTED case (SELLER-API-011) needs object storage, which does not exist in this environment. A local mail sink (Mailpit) now verifies AUTH-API-008, AUTH-API-010, and NOTIFICATION-API-008 with real mail tokens. Nothing was committed or pushed during this phase.
