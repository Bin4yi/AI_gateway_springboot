# STATE.md - LIVE STATUS (update this after every work session; paste it after the core context)

Last updated: 23 Nov 2026 (handover to Gemini).
Current phase: PHASE 1 (Budget core). Current day goal: Budget create / reserve / get working with Redis.
Behind schedule? About 3 days. Phase 1 was planned for 21-23 Nov, but no Phase 1 Java code is written yet (last commit 3d35d94).
Plan to catch up: do Phase 1 on 23-25 Nov, use the 1 Dec buffer, and shorten Phase 2 to 1 day. If still behind on 30 Nov, apply the cut order in 01-MASTER-PLAN.md.

## Checklist (tick with [x] when DONE AND TESTED AND COMMITTED)

### Setup
- [x] Parent pom + 6 modules, docker-compose (Postgres 5433, Redis 6380, Kafka 9092), init.sql creates 4 databases
- [x] .gitignore: CLAUDE.md, .env, agentgate-videos/, *.mp4 ignored

### Policy Service (DONE)
- [x] entity/repository/DTO/service/controller, DENY wins + default deny
- [x] GlobalExceptionHandler (ProblemDetail), 5 Mockito tests, Caffeine cache + eviction

### PHASE 1 - Budget core (21-23 Nov)
- [x] Flyway V1 (budgets, reservations, processed_events, idempotency_keys), reserve.lua tested in real Redis
- [x] Entities Budget / Reservation / ReservationStatus, repositories, DTO records ReserveRequest / ReserveResponse / BudgetResponse
- [ ] CreateBudgetRequest record
- [ ] config/RedisConfig (RedisScript bean)
- [ ] dao/BudgetRedisDao (reserve, release, init, read)
- [ ] exceptions + GlobalExceptionHandler (409 / 404 / 400)
- [ ] BudgetService + BudgetServiceImpl (create, get, reserve with Postgres ledger + undo)
- [ ] BudgetController (POST /budgets, GET /budgets/{tenantId}, POST /budgets/{tenantId}/reserve)
- [ ] ReservationRepository sum queries + BudgetRebuildService + startup runner
- [ ] 5 Mockito tests (BudgetServiceImplTest)

### PHASE 2 - Race test (24-25 Nov)
- [ ] AbstractIntegrationTest (Testcontainers Postgres + Redis)
- [ ] ReservationRaceTest (200 threads, budget 100, exactly 100 succeed) green 5 times
- [ ] Undo test (duplicate actionId leaves Redis reserved unchanged)

### PHASE 3 - Idempotency (26-27 Nov)
- [ ] common: @Idempotent + IdempotencyAspect + exceptions; budget scans com.agentgate.common
- [ ] 5 idempotency tests

### PHASE 4 - Orchestrator v1 (28-30 Nov)
- [ ] application.yml + app class; entities Action / ActionStatus; ActionRepository
- [ ] PolicyClient, BudgetClient, ToolRunner + FakeToolRunner (modes), ActionStateService, ActionServiceImpl, ActionController
- [ ] 5 Mockito tests + manual end-to-end test

### PHASE 5 - Kafka outbox + commit/refund (2-6 Dec)
- [ ] OutboxEvent written in same transaction as final status
- [ ] Outbox poller (FOR UPDATE SKIP LOCKED) -> topic action-events (key = tenantId)
- [ ] Budget listener: commit / refund, processed_events, conditional status updates
- [ ] DefaultErrorHandler + dead letter topic

### PHASE 6 - Saga, cleanup, audit (7-11 Dec)
- [ ] Failure path (10% tool failure) -> refund; cleanup job (HELD past expires_at -> EXPIRED)
- [ ] Saga test with Awaitility; DLT test
- [ ] Audit consumer + hash chain + GET /audit/verify

### PHASE 7 - Resilience (12-14 Dec)
- [ ] Timeouts, retry, circuit breaker on Orchestrator -> Policy and -> Budget; chaos test

### PHASE 8 - Auth + Gateway (16-21 Dec)
- [ ] Tier 1: auth-service issues JWT (act.sub, scope, tenant_id); Policy/Budget/Orchestrator are resource servers
- [ ] Gateway routes + JWT check + Redis rate limit
- [ ] Tier 2 (optional): real RFC 8693 token exchange with Spring Authorization Server

### PHASE 9 - Observability (22-24 Dec, cut-able)
- [ ] Micrometer + Prometheus + Grafana dashboard + tracing (Tempo), virtual threads

### PHASE 10 - Load test + CI (25-29 Dec)
- [ ] k6 script (1,000 agents, 1 tenant), result: overspend = 0, p99 recorded
- [ ] GitHub Actions CI + badge

### PHASE 11 - Ship it (30 Dec - 3 Jan)
- [ ] README (diagram, proof, run it), demo GIF, docs/decisions/*.md, interview practice, v1.0 tag

## Uncommitted or special notes
- Uncommitted on 21 Nov: common/pom.xml (web dependency), orchestrator-service/pom.xml (plugin), orchestrator V1 SQL,
  docs/notes/*, docs/gemini/*.
- agentgate-videos/ (about 1 GB) is inside the repo folder but git-ignored. Do not `git add -f` it.
- Known risks: Docker 29 + Testcontainers API version; slow machine when many JVMs + Docker run; wedmatch uses ports 5432/6379/9000.

## Problems I am stuck on right now
(none)

## What I learned today (3 lines)
(empty)
