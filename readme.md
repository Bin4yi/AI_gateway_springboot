# AgentGate - AI Agent Control Plane

<a href="https://github.com/Bin4yi/AI_gateway_springboot/actions/workflows/ci.yml">
  <img src="https://github.com/Bin4yi/AI_gateway_springboot/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI" />
</a>

<p align="center">
  <img src="docs/media/agentgate-loop.gif" alt="One agent request travelling through AgentGate: AI Agent, Auth, Gateway, Orchestrator, Policy, Budget, Kafka and Audit" width="100%" />
</p>

## Demo Video

<p align="center">
  <a href="https://youtu.be/l4gsMRJAJME">
    <img src="https://img.youtube.com/vi/l4gsMRJAJME/maxresdefault.jpg" alt="Watch the AgentGate demo on YouTube" width="80%" />
  </a>
  <br />
  <em>Watch on YouTube: the full request journey, token exchange, Saga refund, k6 load test and audit verification.</em>
</p>








**AgentGate** is a multi-service Spring Boot 3.5.6 / Java 21 control plane that governs autonomous AI agent tool calls with **RFC 8693 delegated identity**, **default-deny policy evaluation**, **atomic Redis Lua budget enforcement**, **transactional outbox sagas**, and a **tamper-evident SHA-256 audit hash chain**.

Built as a production-style distributed systems architecture, every cross-service boundary is fail-closed, idempotent, observable via Micrometer/Prometheus + `X-Correlation-Id` MDC tracing, and load-tested under 100 concurrent virtual users with k6.

---

## System Architecture



---

## End-to-End Request Lifecycle & Async Saga



---

## Microservices & Local Ports

| Module / Service | Port | Responsibility | Primary Datastore / Infra |
| :--- | :--- | :--- | :--- |
| `gateway-service` | `:8080` | Public WebFlux edge: RSA-2048 JWKS verify, `SCOPE_*` enforcement, Redis Token Bucket (429), spoof-safe `X-Tenant-Id` / `X-Agent-Id` forwarding, `X-Correlation-Id` | Redis 7 (`:6380`) |
| `policy-service` | `:8081` | Default-deny / `DENY`-wins policy engine with Caffeine `@Cacheable` / `@CacheEvict` caching | PostgreSQL 16 (`policy_db`) |
| `budget-service` | `:8082` | Atomic Redis Lua budget holds/commits (`reserve.lua`, `COMMIT_SCRIPT`), `@Idempotent` guard, Kafka consumer (`.DLT`), 5-min `ExpiryJob` | PostgreSQL 16 (`budget_db`), Redis 7, Kafka |
| `orchestrator-service` | `:8083` | Action coordinator: Resilience4j `@Retry` / `@CircuitBreaker` (fail-closed 503), `JdkHttpClient` (1s/2s), Outbox `SKIP LOCKED` poller, SHA-256 Audit consumer + `GET /audit/verify` | PostgreSQL 16 (`orchestrator_db`), Kafka |
| `auth-service` | `:9100` | RSA-2048 JWKS key server, `ALLOWED_SCOPES` allowlist, RFC 8693 Token Exchange (`subject_token` + `actor_token` → 5m narrowed Delegation JWT with `act.sub`) | PostgreSQL 16 (`auth_db`) |
| `common` | — | Shared library: `@Idempotent` AOP guard, RFC 9457 `ProblemDetail` handlers, `X-Correlation-Id` + SLF4J MDC auto-configuration | — |
| **PostgreSQL 16** | `:5433` | Isolated databases (`auth_db`, `policy_db`, `budget_db`, `orchestrator_db`) managed via Flyway migrations | Docker (`5433->5432`) |
| **Redis 7** | `:6380` | Atomic Lua budget counters, WebFlux rate-limit token buckets, idempotency keys (Lettuce) | Docker (`6380->6379`) |
| **Apache Kafka 3.9** | `:9092` | KRaft broker hosting `action-events` and dead-letter topic `action-events.DLT` | Docker (`9092`) |

---

## Concurrency & Integrity Deep Dive



---

## k6 Load-Test Benchmarks & The D24 Race Condition Fix

The full 5-service stack was stress-tested with `loadtest/agentgate-load.js` ramping to **100 concurrent virtual users (VUs)** across 10 isolated tenants, executing full RFC 8693 token exchanges, gateway rate-limiting, policy checks, budget reservations, outbox settlement, and post-run cryptographic audit verification.

| Metric | Result | Target / SLA | Status |
| :--- | ---: | ---: | :--- |
| Peak Virtual Users (VUs) | `100 VUs` | `100 VUs` | Pass |
| Total Requests Processed | `2,318 reqs` | — | Pass |
| Sustained Throughput | `79.5 req/s` | — | Pass |
| End-to-End p95 Latency | `1.24 s` | `< 2.00 s` | Pass |
| HTTP Error Rate | `0.00%` | `< 1.00%` | Pass |
| Broken SHA-256 Audit Chains | `0 / 10 tenants` | `0` | Pass |
| Budget Overspend (Post-D24) | `0` | `0` | Pass |

### Real Bug Caught Under Load: Non-Atomic Redis Commit Race (D24)

During the first 100-VU k6 run, a sub-millisecond overspend appeared even though `reserve.lua` itself was atomic. The original commit path executed two separate Redis commands:

1. `0.0 ms`: `HINCRBY reserved -10` dropped total usage from `500` (`490 used + 10 reserved`) to `490`.
2. `0.1 ms`: A concurrent `reserve.lua (+10)` observed `490 + 10 <= 500` and legitimately granted a new hold.
3. `0.2 ms`: `HINCRBY used +10` completed, pushing total spend to `510 > 500`.

**Fix (D24):** Replaced the two-step commit with a single indivisible Redis Lua script (`COMMIT_SCRIPT` via `EVALSHA`) that decrements `reserved` and increments `used` in one atomic operation on Redis's single-threaded event loop (`490/10` jumps straight to `500/0`). Re-running the 100-VU k6 suite eliminated all overspend.

---

## Key Architecture Decisions (D3–D24)

| ID | Decision | Rationale |
| :--- | :--- | :--- |
| **D3** | Persist `HELD`-only budget reservation rows | Avoids pre-allocating speculative ledger rows; clean state transitions (`HELD` → `COMMITTED` / `REFUNDED` / `EXPIRED`) |
| **D4** | Redis-first atomic reserve + compensating undo on DB failure | Keeps hot-path concurrency checks in single-threaded Redis Lua while preventing orphaned holds if Postgres fails |
| **D5** | No `@Transactional` on `BudgetServiceImpl.reserve()` | Prevents holding DB connections open across Redis network calls; narrows transaction boundary strictly to persistence |
| **D15** | Cap `actualCost` at reserved amount during settlement | Prevents tool-side cost overruns from breaking tenant budget invariants during async Kafka commit |
| **D17** | Separate `ActionStateService` bean for state transitions | Ensures Spring AOP `@Transactional` proxies fire reliably without self-invocation bypass |
| **D18** | Conditional `UPDATE ... WHERE id = :id AND status = 'HELD'` | Makes commit, refund, and expiry mutually exclusive at the SQL row level under concurrent Kafka retries |
| **D19** | `TransactionSynchronization.afterCommit` for Redis updates | Guarantees Redis counters only shift after PostgreSQL commits, avoiding split-brain state on rollback |
| **D20** | `Idempotency-Key` derived from `actionId` | Makes orchestrator-to-budget retries naturally deduplicated across network timeouts |
| **D21** | Configurable tool `failure-rate` for deterministic Saga testing | Enables automated `SagaRefundTest` (Awaitility) and live chaos demos of compensation flows |
| **D22** | Per-reservation transaction in `ReservationExpiryService` | Isolates `ExpiryJob` failures so one locked or malformed hold cannot roll back the entire 5-minute sweep |
| **D23** | SHA-256 `audit_log` with `pg_advisory_xact_lock` + `AuditHashAnchorJob` | Serializes per-tenant chain appends without table locks and anchors chain heads externally every hour |
| **D24** | Single atomic Redis Lua `COMMIT_SCRIPT` | Closes the 0.1 ms interleaving gap between `HINCRBY reserved` and `HINCRBY used` exposed by 100-VU k6 testing |

---

## Quickstart & 2-Minute Live Demo

### Prerequisites

- **Java 21** (Eclipse Temurin) & **Maven 3.9+**
- **Docker Desktop** (PostgreSQL 16, Redis 7, Kafka 3.9, and `grafana/k6`)
- **PowerShell 5.1 / 7+** (for Windows quick-launch & smoke test scripts)

### 1. Start Infrastructure (PostgreSQL, Redis, Kafka)

```bash
docker compose up -d
```

### 2. Launch All 5 Microservices (PowerShell)

```powershell
$services = @("auth-service", "policy-service", "budget-service", "orchestrator-service", "gateway-service")
foreach ($svc in $services) {
    Start-Process pwsh -ArgumentList "-NoExit", "-Command", "mvn -pl $svc spring-boot:run"
}
```

### 3. Run the End-to-End Smoke Test

Verifies RFC 8693 token exchange, Gateway JWKS + scope enforcement, policy evaluation, atomic budget hold/commit, Saga refund, and `GET /audit/verify`:

```powershell
.\scripts\smoke-test.ps1
```

### 4. Run the 100-VU k6 Load Test (Docker)

```powershell
docker run --rm -i --add-host=host.docker.internal:host-gateway `
  -v "${PWD}/loadtest:/scripts" `
  grafana/k6 run /scripts/agentgate-load.js
```

### 5. Run Full CI Test Suite (All 6 Modules + Testcontainers)

```bash
mvn -B test
```

---

## Observability & Verification Endpoints

- **Health & Readiness:** `http://localhost:<port>/actuator/health`
- **Prometheus Metrics:** `http://localhost:<port>/actuator/prometheus` (custom `MeterRegistry` counters for policy decisions, budget holds/commits/refunds, and saga compensations)
- **Audit Chain Integrity:** `GET http://localhost:8083/audit/verify?tenantId=<tenantId>`
- **Distributed Tracing:** Every request propagates `X-Correlation-Id` from `gateway-service` through `RestClient` and Kafka headers into SLF4J MDC logs.
