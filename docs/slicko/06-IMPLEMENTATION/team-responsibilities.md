# Team Responsibilities

**Purpose:** define ownership by role, the handoffs between roles, and what each owner must deliver before coding starts.

**Related:** [development-phases.md](development-phases.md) · [testing-strategy.md](testing-strategy.md) · [../01-ARCHITECTURE/microservices-overview.md](../01-ARCHITECTURE/microservices-overview.md)

> No team size is assumed. Responsibilities are assigned to **roles**; a person may hold more than one role, and a role may be shared. Named assignments are `Pending Decision` PD-41.

## Table of contents

1. [Roles](#1-roles)
2. [Ownership map](#2-ownership-map)
3. [Per-role responsibilities](#3-per-role-responsibilities)
4. [Handoffs](#4-handoffs)
5. [Required deliverables before coding](#5-required-deliverables-before-coding)
6. [Decision rights](#6-decision-rights)
7. [Review and escalation](#7-review-and-escalation)

---

## 1. Roles

| Role | Focus |
|---|---|
| Architecture / Tech Lead | Cross-service contracts, ADRs, standards, architecture review |
| Backend service owner | One or more microservices, end to end |
| Integration owner | Events, saga, gateway, cross-service contracts |
| Frontend owner | One portal and its API integration |
| QA engineer | Test strategy execution, contract and E2E testing |
| Database reviewer | Schema, migrations, indexing, data integrity |
| Security reviewer | Auth, authorisation, secrets, webhook and isolation testing |
| Product / business owner | Policies, rates, acceptance, pending decisions |
| Operations / support lead | Seller review, fulfilment operations, settlement review |

## 2. Ownership map

| Area | Owning role | Consulting |
|---|---|---|
| API and event standards | Architecture | All backend owners |
| Gateway | Integration | Security |
| Auth and User services | Backend owner (identity) | Security |
| Seller service | Backend owner (seller) | Product (approval policy), operations |
| Catalog service | Backend owner (catalog) | Frontend (browse) |
| Inventory service | Backend owner (inventory) | Order owner |
| Cart service | Backend owner (cart) | Frontend |
| Order service | Backend owner (order) | Integration, Inventory, Payment owners |
| Payment service | Backend owner (payment) | Security, finance |
| Commission service | Backend owner (commission) | Finance, product |
| Shipping service | Backend owner (shipping) | Operations |
| Notification service | Backend owner (notification) | Operations |
| Customer portal | Frontend owner (customer) | Catalog, Cart, Order owners |
| Seller portal | Frontend owner (seller) | Seller, Catalog, Inventory owners |
| Admin portal | Frontend owner (admin) | All backend owners |
| Test strategy | QA | Architecture |
| Schema and migrations | Each backend owner, reviewed by database reviewer | — |
| Security posture | Security reviewer | All owners |
| Pending decisions | Product / business owner | Architecture for technical ones |

## 3. Per-role responsibilities

### 3.1 Architecture / Tech Lead

- Owns ADR-001 to ADR-009 and any new ADR.
- Approves changes to service boundaries, database ownership and the event catalogue.
- Chairs architecture review at the end of Stage 0 and before any breaking contract change.
- Resolves cross-team contract disputes.
- Ensures no service reads another's database and no distributed transaction appears.
- Reviews the final consistency of documentation against implementation.

### 3.2 Backend service owner

For each owned service:

- Owns the service document, tables, APIs, events and tests.
- Delivers migrations that run from empty.
- Implements authorisation and ownership checks, not only the happy path.
- Implements outbox publishing and idempotent consumption where applicable.
- Publishes OpenAPI and keeps it aligned with the service document.
- Handles the documented failure scenarios, including compensation calls.
- Provides a local runbook: how to start, test and seed the service.

### 3.3 Integration owner

- Owns the gateway configuration and the route table.
- Owns the saga orchestration contract with the Order owner.
- Owns cross-service timeout, retry and circuit-breaker settings.
- Maintains the DLT and replay procedure.
- Runs integration smoke tests across services at each stage gate.
- Detects and reports contract drift between consumers and producers.

### 3.4 Frontend owner

- Owns one portal's structure, routes, guards and screens.
- Maps every screen to documented APIs; never invents endpoints.
- Implements loading, empty and error states for every screen.
- Keeps validation aligned with API rules and surfaces server field errors.
- Implements permission-aware UI without relying on it for security.
- Reports contract gaps to the owning backend service rather than working around them.

### 3.5 QA engineer

- Owns the test plan mapped to workflows W1–W14.
- Builds and maintains contract tests for APIs and events.
- Owns end-to-end scenarios including failure and concurrency cases.
- Maintains test data: approved seller, published products, commission rules, serviceable pincodes.
- Verifies that pending decisions remain configuration, not hardcoded values.
- Signs off each stage against its exit criteria.

### 3.6 Database reviewer

- Reviews every migration for type correctness, constraints and indexes.
- Confirms money is integer paise, time is `TIMESTAMPTZ`, and no cross-database foreign key exists.
- Confirms unique and partial unique constraints match the documented invariants.
- Reviews query plans for list endpoints before Stage 7.
- Confirms history tables are insert-only.

### 3.7 Security reviewer

- Reviews token validation and the authorisation matrix per endpoint.
- Tests seller and customer isolation, including ID substitution attempts.
- Verifies webhook signature handling over the raw body and replay protection.
- Confirms secrets are configuration, never logged or committed.
- Reviews rate limits, lockout, token rotation and refresh reuse detection.
- Signs off the security section of each service document.

### 3.8 Product / business owner

- Resolves pending decisions in [pending-decisions.md](../07-APPENDICES/pending-decisions.md).
- Approves policies: commission, tax, shipping charges, cancellation, returns, settlement cadence.
- Approves seed data for categories, attributes and rates.
- Accepts the MVP against the checklist.
- Confirms that anything undecided stays configurable.

### 3.9 Operations / support lead

- Runs seller review and product moderation during pilot.
- Runs platform-arranged fulfilment.
- Reviews settlements and records payment references.
- Defines serviceability and carrier usage.
- Provides feedback on admin and seller portal usability.

## 4. Handoffs

| From → To | Artifact | Timing |
|---|---|---|
| Architecture → all | Frozen contracts, ADRs, standards | End of Stage 0 |
| Seller → Catalog/Inventory/Order | Eligibility contract and event payloads | Before Stage 3 |
| Catalog → Cart/Order | Checkout validation and variant lookup contracts | Before Stage 4 |
| Inventory → Order | Reserve/commit/release contract and error codes | Before Stage 5 |
| Payment → Order | Payment context and outcome events | Before Stage 5 |
| Order → Commission/Shipping | Confirmed seller-order payload | Before Stage 6 |
| Backend → Frontend | OpenAPI and sample payloads per endpoint | Before each portal screen |
| Backend → QA | Service document, seed scripts, runnable service | Before stage gate |
| QA → Architecture | Gate report, defects, contract drift | At each gate |

Handoff rule: a handoff is complete only when the consumer has a working example request and response, not a description.

## 5. Required deliverables before coding

Each service owner produces, before implementation:

1. Service README: purpose, responsibilities, exclusions, local run and test instructions.
2. Module list and use cases.
3. Schema proposal: tables, columns, types, constraints, indexes, relationships.
4. ER diagram for owned tables plus external references.
5. REST API list with sample request/response, validation, authorisation and error cases.
6. Kafka producer/consumer list with payload examples and idempotency strategy.
7. Workflow or state diagrams for complex flows.
8. Unit, integration, security and failure test cases.
9. Dependencies on other teams and the exact contract needed.

This package already satisfies items 1–9 at the design level; the service owner's job is to confirm, refine and implement, not to re-invent.

## 6. Decision rights

| Decision | Decides | Consulted | Informed |
|---|---|---|---|
| Service boundary change | Architecture | Affected owners | All |
| Schema change within a service | Service owner | Database reviewer | QA |
| New event or payload change | Producing owner | Consumers, Architecture | QA |
| Breaking API change | Producing owner + Architecture | Consumers | Frontend, QA |
| Business policy (rate, window, SLA) | Product owner | Finance, Operations | Architecture |
| Commission rule semantics | Product owner | Finance, Commission owner | Admin users |
| Security control | Security reviewer | Architecture | All |
| Test gate pass | QA | Architecture | All |
| Stage exit | Architecture + QA | Product | All |

## 7. Review and escalation

| Situation | Path |
|---|---|
| Contract disagreement between two services | Integration owner → Architecture |
| Schema concern | Database reviewer → service owner → Architecture if unresolved |
| Security finding | Security reviewer → service owner → Architecture; blocks the gate if critical |
| Pending decision blocking work | Service owner → Product owner with the deadline and impact |
| Repeated gate failure | Architecture and QA jointly re-plan the stage |
| Production incident (post-MVP) | Operations → service owner → Architecture |

Escalation rule: a blocked decision is escalated with the specific question and the work it blocks, not with a general request for guidance.
