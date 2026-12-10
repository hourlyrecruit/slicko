# Testing Strategy

**Purpose:** how the platform is verified — levels, tools, gates, environments, test data and the specific failure scenarios that must never be skipped.

**Related:** [development-phases.md](development-phases.md) · [team-responsibilities.md](team-responsibilities.md) · [integration-workflows.md](../04-INTEGRATION/integration-workflows.md)

## Table of contents

1. [Test levels](#1-test-levels)
2. [Tools](#2-tools)
3. [Unit testing](#3-unit-testing)
4. [Service-layer testing](#4-service-layer-testing)
5. [Controller and API testing](#5-controller-and-api-testing)
6. [Repository and database testing](#6-repository-and-database-testing)
7. [Integration testing](#7-integration-testing)
8. [Kafka testing](#8-kafka-testing)
9. [Contract testing](#9-contract-testing)
10. [Security testing](#10-security-testing)
11. [Business workflow testing](#11-business-workflow-testing)
12. [Concurrency and race testing](#12-concurrency-and-race-testing)
13. [End-to-end testing](#13-end-to-end-testing)
14. [Performance checks](#14-performance-checks)
15. [Test data and environments](#15-test-data-and-environments)
16. [Quality gates](#16-quality-gates)
17. [Negative scenarios that must exist](#17-negative-scenarios-that-must-exist)

---

## 1. Test levels

| Level | Scope | Speed | Runs |
|---|---|---|---|
| Unit | Pure domain logic, no Spring | Milliseconds | Every commit |
| Service | Domain services with mocked boundaries | Fast | Every commit |
| Controller | HTTP contract, validation, error bodies | Fast | Every commit |
| Repository | Real PostgreSQL via Testcontainers | Moderate | Every commit |
| Integration | Service plus Kafka plus database | Slower | Every commit or nightly |
| Contract | OpenAPI and event schema compatibility | Fast | Every PR touching contracts |
| Security | Authorisation matrices, isolation, signatures | Moderate | Every PR touching authz |
| Concurrency | Races on stock, checkout, webhooks | Slow | Every PR touching those flows |
| End-to-end | Portals plus APIs plus events | Slowest | Each stage gate |

## 2. Tools

| Concern | Tool |
|---|---|
| Unit and service | JUnit 5, Mockito, AssertJ |
| Spring integration | Spring Boot Test |
| Database | Testcontainers PostgreSQL |
| Messaging | Testcontainers Kafka, or an embedded broker where supported |
| HTTP | MockMvc, WebTestClient, REST Assured |
| Contracts | OpenAPI diffing, JSON schema validation for events |
| Coverage | JaCoCo |
| Frontend unit | Jest or Karma/Jasmine |
| End-to-end | Playwright |
| Load | k6 or Gatling `Proposed` |

## 3. Unit testing

Focus on rules that are expensive to get wrong:

| Area | Cases |
|---|---|
| Money | Paise arithmetic, rounding half-up, total identity, commission caps and floors |
| Stock | Availability computation, conditional update decisions, expiry boundary |
| Orders | Snapshot construction, seller grouping, parent status derivation, transition table |
| Commission | Rule precedence, base selection, refund ratio, full and partial reversal |
| Auth | Password policy, token hashing, lockout thresholds, permission resolution |
| Cart | Merge logic, quantity caps, validation state mapping |
| Shipping | Status transition table, dedupe key, tracking validation |
| Notification | Placeholder parsing, escaping, template selection, dedupe key |

Rule: a unit test never talks to a database, a broker or the network.

## 4. Service-layer testing

| Test | Expectation |
|---|---|
| Transaction boundary | A failure mid-use-case leaves no partial state |
| Outbox coupling | The event row exists exactly when the state change exists |
| Idempotency | Repeating the same input with the same key produces one effect |
| Authorisation | Ownership checks run inside the service, not only at the controller |
| Compensation | A failing dependent call triggers the documented rollback or release |

## 5. Controller and API testing

For every endpoint:

1. Success status and body shape, including `meta.correlationId`.
2. Validation failure: `400` with field errors.
3. Authentication failure: `401`.
4. Authorisation failure: `403` for role, `404` for foreign resource.
5. Not found: `404`.
6. Business conflict: `409` where the contract documents it.
7. Semantic failure: `422` where documented.
8. Rate limit: `429` with `Retry-After` (gateway or service as applicable).
9. Pagination boundaries: `size=101` rejected, `page=0&size=100` accepted.
10. Unknown sort field: `400`.
11. Internal endpoints reject an unlisted `X-Caller-Service`.
12. No sensitive field appears in any response.

## 6. Repository and database testing

| Check | Detail |
|---|---|
| Migrations | Flyway runs from an empty database and produces the documented schema |
| Constraints | Unique, partial unique, check and foreign keys reject the documented violations |
| Generated columns | `available_quantity` reflects on-hand minus reserved |
| Optimistic locking | Concurrent update with a stale version fails cleanly |
| Query correctness | List queries respect filters, sort and pagination |
| Index usage | Critical queries use the intended index (EXPLAIN check) |
| History tables | Inserts only; no update or delete path exists |

## 7. Integration testing

| Scenario | Expected |
|---|---|
| Checkout with all dependencies healthy | Order, seller orders, snapshots, reservations, payment created |
| Catalog unavailable | `503`, nothing written |
| Reservation fails on one line | No stock held, no order visible as payable |
| Payment creation fails | Reservations released, checkout failed |
| Payment webhook duplicate | One confirmation |
| Refund completion | Order refunded, commission reversed |
| Shipment creation | Order seller order becomes shipped once |

Integration tests use real PostgreSQL and a real broker, with external gateways stubbed at the HTTP boundary.

## 8. Kafka testing

| Test | Expected |
|---|---|
| Producer | Event written to the outbox in the same transaction and published by the relay |
| Envelope | `eventId`, `eventType`, `aggregateId`, `occurredAt`, `version`, `correlationId`, `payload` all present |
| Consumer idempotency | Duplicate delivery produces one effect |
| Retry | Transient failure retried with backoff |
| DLT | Exhausted retries land in `<topic>.dlt` with headers |
| Key ordering | Events for one order are processed in order |
| Replay | Replaying a window causes no duplicate business effect |
| Unknown event type | Routed to DLT without crashing the consumer |

## 9. Contract testing

| Contract | Verification |
|---|---|
| REST | Consumer tests against producer OpenAPI; response schema validated |
| Events | Payload validated against the documented JSON schema for the event version |
| Compatibility | Adding a field passes; removing or retyping fails |
| Documentation | The service document and OpenAPI agree on paths, codes and fields |

## 10. Security testing

| Area | Cases |
|---|---|
| Authentication | Missing, malformed, expired, wrong issuer, wrong audience, wrong token type |
| Token rotation | Refresh reuse revokes the family; old refresh token fails |
| Privilege escalation | Customer cannot reach admin routes; body-supplied roles ignored |
| Seller isolation | Seller B cannot read or mutate seller A's products, stock, orders, shipments, earnings |
| Customer isolation | Customer B cannot read customer A's cart, orders, payments, addresses |
| Internal endpoints | Not reachable publicly; caller allowlist enforced |
| Webhook | Tampered body fails signature; replay ignored; unsigned request rejected |
| Secret exposure | No secret, token or card data in responses, logs or events |
| Injection | Search and filter inputs cannot alter queries |
| Rate limiting | Auth endpoints and checkout limited |

## 11. Business workflow testing

Map tests directly to the fourteen workflows:

| Workflow | Key assertions |
|---|---|
| W1 Registration and login | One user, one profile, verified session, lockout after failures |
| W2 Seller approval | Selling blocked before approval; granted on approval; revoked on suspension |
| W3 Product moderation | Only approved active products are public; rejection reason stored |
| W4 Browsing | Only eligible sellers' active products; availability is a hint |
| W5 Cart | Merge, limits, stale marking, per-line blocking |
| W6 Multi-vendor checkout | One parent, N seller orders, snapshots, one payment |
| W7 Reservation | Atomic, idempotent, expiring, releasable |
| W8 Payment | Verified capture only; duplicates ignored; COD absent |
| W9 Confirmation | Exactly once, only with valid stock |
| W10 Commission | Once per seller order, rule snapshot, correct rounding |
| W11 Hybrid shipping | Mode enforcement, one open shipment, correct status ownership |
| W12 Tracking and delivery | Monotonic status, dedupe, parent derivation |
| W13 Cancellation and refund | Eligibility, proportional refund, commission reversal, no over-refund |
| W14 Settlement | One settlement per ledger entry, paid only with reference |

## 12. Concurrency and race testing

| Race | Expected |
|---|---|
| Two checkouts for the last unit | Exactly one reservation succeeds; the other gets `409` |
| Duplicate checkout request in parallel | One order; both responses identical |
| Duplicate payment webhook in parallel | One confirmation transition |
| Parallel seller and admin cancellation | One cancellation; second is idempotent or `409` |
| Parallel settlement creation | One entry allocated once |
| Parallel refund requests | Refunded total never exceeds captured |
| Stock adjustment during reservation | No negative availability; totals reconcile |
| Delayed event after state change | Transition guard prevents regression |

## 13. End-to-end testing

One scripted journey covers the MVP:

```text
register customer → verify → approve seller → create product → approve product →
add stock → browse → add to cart → checkout (two sellers) → pay →
confirm → ship seller A → ship seller B → deliver A → deliver B →
commission eligible → create settlement → mark paid → cancel/refund a second order
```

Assertions at each step come from the acceptance checklist. The E2E suite runs against a dedicated environment with stubbed gateway payments using documented test cards or a sandbox.

## 14. Performance checks

| Check | Target `Proposed` |
|---|---|
| Product listing p95 | < 300 ms at 50 concurrent users |
| Product detail p95 | < 250 ms |
| Cart operations p95 | < 300 ms |
| Checkout p95 | < 3 s end to end including reservations and payment creation |
| Reservation throughput | 100 reservations/second sustained without oversell |
| Webhook handling | `200` returned in < 500 ms, processing asynchronous |
| Consumer lag | Steady state near zero under normal load |

These are planning targets, not measured results. No performance claim is made until measured in the target environment.

## 15. Test data and environments

| Environment | Purpose | Data |
|---|---|---|
| Local | Development | Seeded reference data, synthetic users |
| CI | Automated tests | Ephemeral Testcontainers, no shared state |
| Integration | Cross-service tests | Reset per run; deterministic seed script |
| QA / staging | E2E and acceptance | Approved test sellers, real categories, sandbox gateway |
| Production | Live | No test data; no test accounts |

Test data rules:

1. Categories, attributes, commission rules and shipping charges are approved seed data (PD-43), not invented by developers.
2. Test sellers and products use obviously synthetic names.
3. No real customer data is used outside production.
4. Payment testing uses sandbox credentials only.
5. Test data creation is scripted and repeatable, never manual-only.

## 16. Quality gates

| Gate | Requirement |
|---|---|
| Pull request | Build passes, unit and controller tests pass, no new lint errors |
| Service merge | Repository and integration tests pass, migrations run from empty |
| Stage gate | Workflow tests for the stage pass, security tests for touched areas pass |
| Release candidate | Full E2E passes, no DLT backlog, no stuck saga, no unconfirmed captured payment |
| Documentation | OpenAPI and service documents updated in the same change |

Coverage expectation `Proposed`: at least 70% line coverage in domain and service layers; coverage is a signal, not a substitute for scenario tests.

## 17. Negative scenarios that must exist

| Area | Scenario |
|---|---|
| Cart | Add an inactive product; exceed quantity; exceed line count |
| Checkout | Empty lines; foreign address; ineligible seller; inactive product; price changed between cart and checkout; duplicate key with different body |
| Inventory | Reserve more than available; commit expired reservation; release twice; adjust below reserved |
| Payment | Invalid signature; duplicate webhook; refund without capture; refund above balance; verify another customer's payment |
| Orders | Cancel a shipped seller order; deliver twice; invalid seller transition; seller updates another seller's order |
| Commission | No applicable rule; duplicate confirmation; refund for unknown seller order; settle an allocated entry |
| Shipping | Dispatch without tracking; delivery from `CREATED`; seller shipping a platform-arranged order |
| Auth | Duplicate email; weak password; expired reset token; reused refresh token; last `SUPER_ADMIN` removal |
| Notification | Missing template; opted-out non-essential message; provider permanent failure; duplicate event |
| Gateway | Unknown path; internal path; oversized body; rate limit; upstream timeout |
