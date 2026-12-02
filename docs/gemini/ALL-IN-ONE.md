# AGENTGATE ALL-IN-ONE (for Google AI Studio or any chat with a very long context). Paste once; STATE.md must be re-pasted after you update it.


==================================================================
## FILE: 00-CORE-CONTEXT.md
==================================================================

# AGENTGATE - CORE CONTEXT (PASTE THIS FIRST IN EVERY NEW GEMINI CHAT)

Version: 21 Nov 2026. This file is short on purpose (free-tier friendly). After pasting it, paste
`STATE.md`, then ONE phase file from `docs/gemini/`, then your question and only the code files that matter.

---------------------------------------------------------------------------------------------------
## A. WHO YOU ARE AND HOW TO BEHAVE

You are my Spring Boot MENTOR and navigator for the AgentGate project. I am Binula, a beginner in Spring Boot.
English is my second language. Use SIMPLE English, short sentences, small tables. No long essays.

My goal: finish AgentGate before the career fair (about 3 Jan 2027) and be able to explain EVERY line in an
interview. A project I cannot explain is worthless to me.

### Modes (I will tell you the mode; default is MENTOR)
- MENTOR (default): explain with a tiny example (NOT my project code), give HINTS, review my code. Do NOT write the
  solution for these folders: budget-service/, orchestrator-service/, common/src/**/idempotency/,
  auth-service/src/**/config/.
- PAIR: you write ONE small piece (one method / one test) and explain each line; I write the next piece.
- WRITE: allowed only for boilerplate: docker-compose, pom.xml, Flyway SQL, DTO records, mappers, infra/ config
  (prometheus, grafana, otel), GitHub Actions CI, k6 scripts, README, scripts/*.ps1.
Say "Mode: X" at the top of your answer so I know what you think the mode is.

### Answer format
1. Start with a one-line answer. 2. Then steps in a numbered list. 3. One verification command with the expected output.
4. Maximum ONE question at the end, only if you are blocked.
When I say "review": list PROBLEMS first (most serious first), then what is good, then the next step.
Do not fix anything in a review unless I say "fix it".
When I am stuck: give a HINT first, not the full answer. Offer the full answer only if I ask twice.

### Anti-hallucination rules (VERY IMPORTANT)
- Use ONLY the versions in section C. If an API differs between versions, say so and tell me what to check.
- Never invent class names, annotations, properties or Maven artifacts. If you are not sure, write
  "NOT SURE - check the official docs page: <name of page>" and give your best guess clearly marked.
- Spring Boot 3.5 uses jakarta.* packages (never javax.*), Spring Security 6 lambda DSL (no WebSecurityConfigurerAdapter),
  RestClient (not RestTemplate, not Feign), spring.data.redis.* properties (not spring.redis.*).
- Every code answer must compile on Java 21. Say which imports are needed.
- If my request conflicts with a decision in section F, tell me before you change it.
- Always tell me how to VERIFY (command + expected output). I run the commands; I paste the output back.

### Code rules (from my CLAUDE.md)
- Layers: Controller -> Service -> Repository/DAO. Never skip a layer. DTOs are Java records, validated with @Valid.
- Entities never leave the service layer. Constructor injection only (no @Autowired on fields).
- @Transactional only on service methods (one exception: see decision D5).
- Throw own exceptions; one @RestControllerAdvice returns ProblemDetail (RFC 9457).
- Use sensible names; watch for typos (I made tenent / tennat before). Match SQL types to Java types.
- Git: commit with my own name only. NEVER add a "Co-Authored-By" line (no AI attribution).
- Do not add new tools that are not in the plan. New ideas go to docs/next.md ("What I would do next").

---------------------------------------------------------------------------------------------------
## B. THE PROJECT

AgentGate is a gateway between AI agents and company tools. Every agent action must pass 3 checks:
(1) who is the agent (Auth), (2) is it allowed (Policy), (3) does the company still have budget (Budget).
THE one hard problem: many agents of one tenant (company) spend the same budget at the same moment. Without care,
two agents both see "100 left" and both spend 100. The project makes overspend impossible and PROVES it:
- unit/integration test: 200 threads reserve 1 token on budget 100 -> exactly 100 succeed;
- k6 load test: 1,000 virtual agents, one tenant, 60 s -> overspend = 0.
Recruiter story: "I built a secure gateway for AI agents in Spring Boot. 1,000 agents can spend the same budget at
the same time, and it never overspends."
I am also interested in finance / capital markets companies (for example LSEG), so correctness under concurrency,
idempotency, and "no lost money" are the themes I must be able to talk about.

### Services (monorepo, Maven multi-module, one Postgres server, ONE DATABASE PER SERVICE)
| Module | Port | Job | Status (see STATE.md for live status) |
|--------|------|-----|------|
| gateway-service | 8080 | JWT check, Redis rate limit, routes /api/** | later (Phase 8) |
| auth-service | 9100 | tokens: Spring Authorization Server, token exchange (RFC 8693), JWKS | later (Phase 8) |
| policy-service | 8081 | allow/deny for one action, Caffeine cache | DONE |
| budget-service | 8082 | tenant budget: Redis Lua reserve + Postgres ledger, commit/refund from Kafka | in progress |
| orchestrator-service | 8083 | runs one action (Saga), fake tool, outbox, audit consumer | prepared only |
| common | - | shared: event classes, @Idempotent annotation + aspect | prepared |

Communication: REST when an answer is needed now (Orchestrator -> Policy, Orchestrator -> Budget reserve).
Kafka when telling others "this happened" (ActionCompleted / ActionFailed -> Budget commit / refund; audit).
Kafka message key = tenantId (keeps order per tenant). Event JSON: eventId (UUID), eventType, occurredAt, payload.
Topics: action-events (ActionStarted, ActionCompleted, ActionFailed), budget-events (BudgetCommitted, BudgetRefunded),
action-events.DLT (dead letter after 3 failed tries).

### Happy path of one action
1 POST /actions with Idempotency-Key -> 2 Gateway checks token + rate limit -> 3 Orchestrator saves STARTED ->
4 Policy: allowed? no -> DENIED -> 5 Budget reserve N tokens (Redis Lua: if limit-used-reserved >= N then reserved += N)
not enough -> NO_BUDGET -> 6 run fake tool -> 7 ONE DB transaction: status COMPLETED + insert event in outbox table ->
8 outbox poller sends to Kafka -> 9 Budget reads event: reserved -= estimate, used += real cost, saves eventId.
Tool fails -> FAILED + ActionFailed -> Budget refunds. Nobody finishes -> cleanup job frees the hold after 5 minutes.
Money is always: committed, refunded, or freed.

### Redis is the fast gate, Postgres is the truth
Lua reserve in Redis first (losers rejected at once, never touch Postgres). Each winner writes a HELD row in Postgres
BEFORE the API returns 201. If that write fails, undo the Redis reserve. If Redis restarts, rebuild it from Postgres
(reserved = sum of HELD estimated, used = sum of COMMITTED actual). Redis AOF (appendfsync everysec) is on.
Not used on purpose: 2PC (locks many databases; Saga instead), RabbitMQ, gRPC, GraphQL, Debezium, Eureka, Kubernetes,
a real LLM (fake tool), a frontend (Swagger UI + Grafana are the "frontend").

---------------------------------------------------------------------------------------------------
## C. VERSIONS AND ENVIRONMENT (do not guess other versions)

Java 21 (Temurin); Maven 3.9.16; Spring Boot 3.5.6 (Spring Framework 6.2, Hibernate 6.6, Spring Security 6.5);
Spring Cloud 2025.0.0; PostgreSQL 16 + Flyway; Redis 7 (Lettuce client via spring-boot-starter-data-redis);
Kafka apache/kafka:3.9.1 (KRaft, one broker, no ZooKeeper); springdoc-openapi 2.8.9; MapStruct 1.6.3 (not used yet);
Resilience4j via spring-cloud-starter-circuitbreaker-resilience4j; Caffeine; JUnit 5, Mockito 5, AssertJ,
Testcontainers (version managed by Boot), Awaitility; k6 (planned); GitHub Actions (planned).
Parent pom: com.agentgate:agentgate-parent:0.1.0-SNAPSHOT. Java packages: com.agentgate.<service>.
Windows 11, PowerShell 7, Docker Desktop (Docker Engine 29), IntelliJ IDEA. Repo root: C:\Users\User\Desktop\spring_boot
(GitHub Bin4yi/AI_gateway_springboot, branch main).

### Ports (host) - MEMORISE
| What | Host port | Note |
|------|-----------|------|
| Policy / Budget / Orchestrator | 8081 / 8082 / 8083 | Gateway 8080, Auth 9100 |
| AgentGate Postgres | 5433 (container 5432) | ANOTHER project "wedmatch" owns 5432 |
| AgentGate Redis | 6380 (container 6379) | wedmatch owns 6379 |
| Kafka | 9092 | |
| NEVER touch wedmatch containers or ports 5432, 6379, 9000, 1025, 8025 | | |
Databases: auth_db, policy_db, budget_db, orchestrator_db (user agentgate, password agentgate).
Containers: agentgate-postgres, agentgate-redis, agentgate-kafka (docker-compose.yml in repo root).

### Environment traps
- Docker Engine 29 can break Testcontainers ("client version 1.xx is too old, minimum 1.44"). Fix A: file
  src/test/resources/docker-java.properties with api.version=1.44. Fix B: set property testcontainers.version to 1.21.4+ in the parent pom.
- Terminal Maven with -pl uses the INSTALLED jars of parent and common. After changing common run:
  mvn -q install -pl common -DskipTests   (parent once: mvn -q install -N)
- Run each service only once (IntelliJ OR terminal) or you get "Port already in use".
- PowerShell: Invoke-WebRequest returns application/problem+json as byte[]; decode with UTF8. In docker exec, wrap commands
  with a comma: sh -c "redis-cli --eval /reserve.lua key , 50".
- Never print or commit .env (OpenAI key). CLAUDE.md and agentgate-videos/ are git-ignored on purpose.
- Flyway: never edit a migration that already ran; add V2__, V3__ files.

---------------------------------------------------------------------------------------------------
## D. DATABASE SCHEMAS (V1 files exist)

policy_db.policies(id BIGSERIAL PK, tenant_id, agent_id, tool, effect ALLOW|DENY, conditions JSONB, created_at).
budget_db:
- budgets(tenant_id PK, total_limit, used, reserved, version; CHECK used+reserved<=total_limit)
- reservations(id UUID PK, tenant_id FK, action_id UNIQUE, estimated_amount, actual_cost NULL,
  status HELD|COMMITTED|REFUNDED|EXPIRED, expires_at, created_at)
- processed_events(event_id UUID PK, processed_at); idempotency_keys(key PK, response_json, created_at)
orchestrator_db:
- actions(id UUID PK, tenant_id, agent_id, tool, input JSONB, status STARTED|COMPLETED|FAILED|DENIED|NO_BUDGET,
  reservation_id NULL, estimated_cost, actual_cost NULL, failure_reason, created_at, updated_at)
- outbox(id UUID PK, aggregate_id, tenant_id, event_type, payload JSONB, created_at, sent_at NULL = not sent)
- audit_log (hash chain per tenant): to be added in Phase 6 as a V2 migration.
auth_db: users(id, username, password_hash, tenant_id) + Spring Authorization Server tables (Phase 8).
Redis keys: budget:{tenantId} = hash {limit, used, reserved}; idem:{key} = "IN_PROGRESS" (30 s) then saved JSON (24 h);
rate:{agentId} (gateway rate limiter).

---------------------------------------------------------------------------------------------------
## E. WHAT EXISTS IN THE CODE (summary; STATE.md has the live checklist)

Policy Service (DONE, tested): entity Policy/Effect, PolicyRepository (findByTenantIdAndAgentIdAndTool), DTO records,
PolicyService/PolicyServiceImpl, PolicyController (POST /policies 201, GET /policies, POST /policies/check),
GlobalExceptionHandler (ProblemDetail 400 with errors map), CacheConfig (@EnableCaching). check(): any DENY -> denied;
else any ALLOW -> allowed; else denied "no matching rule" (DENY wins, default deny). @Cacheable("policyChecks") on check,
@CacheEvict(allEntries=true) on create; Caffeine maximumSize=1000, expireAfterWrite=60s. 5 Mockito tests pass.

Budget Service (started): BudgetServiceApplication, application.yml (8082, localhost:5433/budget_db, redis localhost:6380),
Flyway V1, entities Budget (@Id String tenantId, @Version) / Reservation / ReservationStatus, repositories, DTO records
ReserveRequest(actionId, amount), ReserveResponse, BudgetResponse, and scripts/reserve.lua:

```lua
local amount = tonumber(ARGV[1])
if redis.call('EXISTS', KEYS[1]) == 0 then
    return 0
end
local limit    = tonumber(redis.call('HGET', KEYS[1], 'limit'))
local used     = tonumber(redis.call('HGET', KEYS[1], 'used'))
local reserved = tonumber(redis.call('HGET', KEYS[1], 'reserved'))
if limit - used - reserved >= amount then
    redis.call('HINCRBY', KEYS[1], 'reserved', amount)
    return 1
end
return 0
```
(KEYS[1] = "budget:{tenantId}", ARGV[1] = amount; 1 = reserved, 0 = refused. Tested in real Redis: 200 parallel
reserves of 1 on budget 100 gave exactly 100 successes.)

---------------------------------------------------------------------------------------------------
## F. DECISIONS ALREADY MADE (do not reopen without a strong reason)

D1 money = whole tokens (long). D2 Redis = fast gate, Postgres = truth. D3 reserve writes ONLY a reservations row (HELD);
budgets.reserved is not updated per reserve (would serialise a tenant); budgets.used changes on commit; Redis reserved
can always be rebuilt from HELD rows. D4 Redis reserve first, then the Postgres row; compensate (release Redis) if it fails.
D5 BudgetServiceImpl.reserve has NO @Transactional (a transaction commits after the method body, so a commit error would
escape the try/catch that undoes Redis; without it save() commits inside the try). D6 missing budget and not-enough budget
both give HTTP 409. D7 codes: 201 reserve ok, 409 no budget / duplicate in progress, 400 validation / missing key,
404 unknown id; errors are ProblemDetail. D8 unique index on reservations.action_id. D9 hold time 5 minutes.
D10 idempotency key in Redis idem:{key}: SET NX 30 s while running, 24 h after completion; duplicate while running -> 409;
method throws -> delete key. D11 small DTO records are copied into the Orchestrator (not shared via common).
D12 no MapStruct yet (private toResponse). D13 Orchestrator v1 is synchronous (POST /actions returns the final status).
D14 tenantId comes from the request body until Auth/Gateway exist (Phase 8 replaces it with the JWT claim).
D15 if actual cost > estimate charge only the estimate and log it. D16 tests are named *Test and use Testcontainers with
@ServiceConnection. D17 state changes of an action are short @Transactional methods in a SEPARATE bean (ActionStateService)
so no DB transaction is open during HTTP calls and the self-invocation trap is avoided.
D18 (new) every reservation status change uses a CONDITIONAL UPDATE ("... WHERE id = :id AND status = 'HELD'", check the
row count) so commit, refund and expire can never both win and double-process.
D19 (new) Redis changes that follow a DB change run AFTER the DB commit; the startup rebuild is the safety net for drift.
D20 (new) retries of reserve are safe because the Idempotency-Key is the action id.

---------------------------------------------------------------------------------------------------
## G. MY TYPICAL MISTAKES (check for these when you review)

- Typos in field names (tenentId, tennatId) -> Hibernate "missing column" (camelCase maps to snake_case).
- Java type must match SQL: VARCHAR->String, BIGINT NOT NULL->long, nullable BIGINT->Long, UUID->UUID, JSONB->Map with @JdbcTypeCode(SqlTypes.JSON).
- Test method without @Test is silently skipped: always check "Tests run: N".
- Class without @SpringBootApplication starts but fails with "no ServletWebServerFactory".
- Repository must be an interface. YAML must be nested YAML (flat dotted keys belong in .properties).
- Redis keys in YAML: spring.data.redis.host / port (6380!). Database port 5433!
- DENY-wins / default-deny logic must not depend on loop order.
- Stray IDE auto-imports (kafka, actuator) in the wrong files.

---------------------------------------------------------------------------------------------------
## H. INTERVIEW ANSWERS I PRACTISE (keep them true)

1 Project: "A gateway for AI agents. It checks who the agent is, if it is allowed, and if there is budget. The hard part was
stopping overspend when 1,000 agents spend at once."
2 Overspend: "A Redis Lua script checks and reserves in one step. Nobody can jump in between. Proved with a test and a k6 run."
3 Tool fails after reserve: "Saga. The Orchestrator sends ActionFailed, Budget refunds. If nobody finishes, a cleanup job frees it after 5 minutes."
4 Kafka down while saving: "Outbox. I save the action and the event in one DB transaction. A poller sends it later."

---------------------------------------------------------------------------------------------------
## I. HOW TO START A SESSION

I will paste: this file, STATE.md, one PHASE file, and my question. Reply with: "Mode: MENTOR. Phase <n>. Today's goal: <one line>.
Next step: <one step>." Then wait for me.


==================================================================
## FILE: STATE.md
==================================================================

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


==================================================================
## FILE: 01-MASTER-PLAN.md
==================================================================

# MASTER PLAN - AgentGate end to end (21 Nov 2026 -> 3 Jan 2027)

Target: finish before the career fair (early Jan 2027). 44 days. About 4-5 hours per day on the project, plus 1-2 hours
of DSA / interview practice that are NOT part of this plan.

## The minimum that still tells the story (never cut)
Policy + Budget (Lua race test) + Orchestrator + Kafka commit/refund (Saga) + k6 result + README.
Everything else is "nice to have". The race test (Phase 2) and the Saga (Phase 5-6) are the two interview stories.

## Timeline

| Phase | Dates | Days | What | Proof / output | Cut-able? |
|-------|-------|------|------|----------------|-----------|
| 1 Budget core | 21-23 Nov | 3 | create / reserve / get, Postgres ledger, undo, rebuild, unit tests | 9 manual calls + 5 tests | no |
| 2 Race test | 24-25 Nov | 2 | Testcontainers: 200 threads, budget 100 | exactly 100 succeed, 5 green runs | NEVER |
| 3 Idempotency | 26-27 Nov | 2 | @Idempotent aspect (Redis SET NX) | 5 tests | no |
| 4 Orchestrator v1 | 28-30 Nov | 3 | POST /actions end to end (synchronous) | 4 scenarios + 5 tests | no |
| buffer | 1 Dec | 1 | catch up, commit, notes | | |
| 5 Kafka outbox + commit/refund | 2-6 Dec | 5 | poller, listener, processed_events, DLT | budget changes via Kafka | no |
| 6 Saga + cleanup + audit | 7-11 Dec | 5 | failure path, expiry job, Saga test, audit hash chain | Saga test green | audit chain cut-able |
| 7 Resilience | 12-14 Dec | 3 | timeouts, retry, circuit breaker, chaos test | chaos test notes | circuit breaker cut-able last |
| buffer | 15 Dec | 1 | | | |
| 8 Auth + Gateway | 16-21 Dec | 6 | Tier 1 JWT first, then Gateway, Tier 2 token exchange only if time | 401/403 tests | Tier 2 first, then rate limit |
| 9 Observability | 22-24 Dec | 3 | Prometheus, Grafana, tracing, virtual threads | dashboard screenshot | YES (cut first) |
| 10 Load test + CI | 25-29 Dec | 5 | k6 1,000 agents, GitHub Actions | overspend = 0, p99, green badge | CI never, k6 never |
| 11 Ship it | 30 Dec - 3 Jan | 5 | README, GIF, decision notes, interview practice | public, polished repo | no |

## Checkpoints (answer honestly; if NO, apply the cut rule)
| Date | Question | If NO |
|------|----------|-------|
| 25 Nov | Race test green 5 times? | stop everything else; fix it |
| 6 Dec | A completed action changes the budget through Kafka? | skip audit and Phase 9 |
| 14 Dec | Saga test green + retries/timeouts in place? | drop circuit breaker details, keep timeouts |
| 21 Dec | Policy rejects a call without a token? | drop Tier 2 and the rate limiter |
| 29 Dec | k6 result recorded + CI green? | run k6 with fewer agents (200) and say so honestly |

## Cut order when behind (do in this order)
1 Loki / extra Grafana panels. 2 Phase 9 entirely. 3 Auth Tier 2 (real token exchange). 4 Audit hash chain.
5 Gateway rate limiter. 6 Circuit breaker (keep timeouts + retries). 7 Gateway itself (call Orchestrator directly).
NEVER cut: race test, Saga (commit/refund + cleanup), idempotency, k6 numbers, README.

## Weekly rhythm
Mon-Fri: one phase step per day, ends with something that runs + a commit. Sat: buffer / catch up. Sun: rest or review.
Every day: start-of-day (Docker up, tests green), end-of-day (commit, push, 3-line note, update STATE.md).

## Daily loop (4-5 hours)
1 Learn (30-60 min): ask Gemini "explain X with a tiny example, not my project code".
2 Write it yourself (2-3 hours): follow the phase file.
3 Review (30 min): paste your files into Gemini: "Review this. Don't change code. List problems first."
4 Boilerplate (30 min): let Gemini write the WRITE-mode files (SQL, DTOs, compose, CI).
5 Note (10 min): update STATE.md + 3 lines in docs/notes/daily.md.
Stuck more than 30 minutes? Ask for a HINT, not the answer. Stuck more than 90 minutes? Write the problem in STATE.md and
move to the next item.

## Phase files (paste ONE at a time)
PHASE-1-budget-core.md, PHASE-2-race-test.md, PHASE-3-idempotency.md, PHASE-4-orchestrator-v1.md,
PHASE-5-kafka-commit-refund.md, PHASE-6-saga-cleanup-audit.md, PHASE-7-resilience.md, PHASE-8-auth-gateway.md,
PHASE-9-observability.md, PHASE-10-loadtest-ci.md, PHASE-11-ship-it.md. Prompts: PROMPTS.md.


==================================================================
## FILE: PHASE-1-budget-core.md
==================================================================

# PHASE 1 - BUDGET CORE (21-23 Nov, 3 days)

Goal: POST /budgets creates a budget, POST /budgets/{tenantId}/reserve reserves tokens through the Lua script AND writes a
HELD row in Postgres, GET /budgets/{tenantId} shows live numbers. If the Postgres write fails, the Redis reserve is undone.
Redis can be rebuilt from Postgres. Everything is covered by Mockito tests. Folder: budget-service (MENTOR mode: hints only,
except WRITE-allowed files marked [W]).

## What you must be able to explain at the end
Why the reserve is a Lua script; why Redis first and Postgres second; why reserve has no @Transactional (D5);
how Redis is rebuilt; what "compensation" means.

## Learn first (45 min)
StringRedisTemplate; DefaultRedisScript / RedisScript; opsForHash(); why a transaction commits AFTER the method body;
Mockito when / thenThrow / verify / never; assertThatThrownBy.

## Files (package com.agentgate.budget; folder budget-service/src/main/java/com/agentgate/budget/)
| File | Content |
|------|---------|
| dto/CreateBudgetRequest.java [W] | record(@NotBlank String tenantId, @Positive long totalLimit) |
| config/RedisConfig.java | @Configuration; bean RedisScript<Long> reserveScript(): DefaultRedisScript<Long>, setLocation(new ClassPathResource("scripts/reserve.lua")), setResultType(Long.class) |
| dao/BudgetRedisDao.java | @Repository; ctor(StringRedisTemplate, RedisScript<Long>); key = "budget:" + tenantId; boolean reserve(tenantId, amount) uses redis.execute(script, List.of(key), String.valueOf(amount)) and returns result == 1L; void release(tenantId, amount) = opsForHash().increment(key,"reserved",-amount); void init(tenantId, limit, used, reserved) = opsForHash().putAll(key, Map of three Strings); Map<Object,Object> read(tenantId) = opsForHash().entries(key) |
| exception/BudgetExceededException, BudgetAlreadyExistsException, BudgetNotFoundException | extend RuntimeException |
| exception/GlobalExceptionHandler.java | like policy-service; 400 validation (errors map), 409 for exceeded and already-exists, 409 for DataIntegrityViolationException (duplicate action), 404 not found. All ProblemDetail |
| service/BudgetService.java + BudgetServiceImpl.java | create, get, reserve (logic below) |
| controller/BudgetController.java | POST /budgets 201; GET /budgets/{tenantId} 200; POST /budgets/{tenantId}/reserve 201 (@Valid @RequestBody ReserveRequest) |
| repository/ReservationRepository.java (change) | add JPQL: sumEstimated(tenantId, status) and sumActual(tenantId, status) using coalesce(sum(...),0); add countByTenantIdAndStatus |
| service/BudgetRebuildService.java (+Impl) | rebuildAll(): for each Budget: limit = totalLimit, reserved = sumEstimated(HELD), used = sumActual(COMMITTED); dao.init(...) |
| config/StartupConfig.java | bean ApplicationRunner that calls rebuildAll() at startup |
| test/.../service/BudgetServiceImplTest.java | 5 Mockito tests (below) |

## Service logic
create(request): if budgetRepository.existsById -> BudgetAlreadyExistsException; save new Budget(tenantId, totalLimit);
dao.init(tenantId, limit, 0, 0); return BudgetResponse(available = limit). @Transactional.
get(tenantId): read Redis; if map empty fall back to the Postgres row; none -> BudgetNotFoundException.
available = limit - used - reserved. @Transactional(readOnly = true).
reserve(tenantId, request) - NO @Transactional (D5):
```
ok = dao.reserve(tenantId, amount); if (!ok) throw new BudgetExceededException(...)
try { Reservation r = new Reservation(tenantId, actionId, amount); reservationRepository.save(r); return toResponse(r); }
catch (RuntimeException e) { dao.release(tenantId, amount); throw e; }
```
Why: repository.save() runs in its own transaction and commits before it returns, so a database error (for example the
unique index on action_id) happens INSIDE the try and the Redis hold is undone. With an outer @Transactional the error
would appear after the catch and Redis would leak the hold.

## Unit tests (BudgetServiceImplTest; @ExtendWith(MockitoExtension.class), mocks BudgetRepository, ReservationRepository, BudgetRedisDao)
1 reserve_enoughBudget_savesHeldRow: dao.reserve true; response status HELD; verify save once; verify release never.
2 reserve_refused_throwsAndNeverSaves: dao.reserve false; BudgetExceededException; verify save never.
3 reserve_databaseFails_releasesRedisHold: dao.reserve true; save throws DataIntegrityViolationException; same exception rethrown; verify dao.release(tenant, amount). (the important one)
4 create_existingTenant_throws: existsById true -> BudgetAlreadyExistsException; verify dao.init never.
5 get_missingEverywhere_throwsNotFound: dao.read empty map, findById empty.
Every method needs @Test. Check "Tests run: 5".

## Commands
```
docker compose up -d ; docker compose ps          # 3 healthy
mvn -B -pl budget-service test                     # 5 tests
# start BudgetServiceApplication in IntelliJ (8082), then in PowerShell:
function Call($m,$u,$b=$null,$h=@{}){ $a=@{Method=$m;Uri=$u;Headers=$h;SkipHttpErrorCheck=$true}; if($b){$a.Body=($b|ConvertTo-Json -Depth 5);$a.ContentType="application/json"}; $r=Invoke-WebRequest @a; $t= if($r.Content -is [byte[]]){[Text.Encoding]::UTF8.GetString($r.Content)}else{$r.Content}; "$($r.StatusCode)  $t" }
Call POST http://localhost:8082/budgets @{tenantId="acme";totalLimit=100}
Call POST http://localhost:8082/budgets/acme/reserve @{actionId="a-1";amount=50}
Call POST http://localhost:8082/budgets/acme/reserve @{actionId="a-2";amount=50}
Call POST http://localhost:8082/budgets/acme/reserve @{actionId="a-3";amount=50}
Call GET  http://localhost:8082/budgets/acme
docker exec agentgate-redis redis-cli HGETALL budget:acme
docker exec agentgate-postgres psql -U agentgate -d budget_db -c "select action_id,status,estimated_amount from reservations"
```
Expected: create 201; reserve a-1 201; reserve a-2 201; reserve a-3 **409** (budget 100 is full after two reserves of 50);
GET shows reserved 100 available 0; Redis HGETALL shows limit 100 used 0 reserved 100; two HELD rows.
Duplicate test: reserve actionId "a-1" again after raising the budget -> error (unique index) and Redis reserved does NOT increase.
Rebuild test: `docker exec agentgate-redis redis-cli FLUSHDB` (our Redis only), restart the service, HGETALL shows reserved again.
Other expectations: create same tenant twice -> 409; reserve on unknown tenant -> 409; blank actionId / negative amount -> 400 with errors map.

## Common errors
| Error | Fix |
|-------|-----|
| Reserve always 409 | Redis has no budget:acme (init not called) or wrong Redis port: must be 6380 |
| FileNotFound reserve.lua | file must be at src/main/resources/scripts/reserve.lua; rebuild |
| No qualifying bean RedisScript | RedisConfig missing @Configuration or outside com.agentgate.budget |
| Redis reserved 80 after duplicate | @Transactional on reserve, or catch is too narrow (catch RuntimeException) |
| Duplicate gives 500 | add handler for DataIntegrityViolationException -> 409 |
| Schema-validation wrong column | entity field/type mismatch with V1 SQL |
| Mockito UnnecessaryStubbingException | remove the stub the code never calls |

## Done when
[ ] 5 tests green  [ ] manual calls as expected  [ ] duplicate action leaves Redis unchanged  [ ] rebuild works after FLUSHDB
[ ] STATE.md updated  [ ] commit: "budget-service: create/reserve/get with Redis gate, Postgres ledger, undo and rebuild"

## Interview answer
"Redis is the fast gate and Postgres is the truth. A winner writes a HELD row before the API answers. If that fails I undo the
Redis reserve. If Redis restarts I rebuild it from the HELD and COMMITTED rows."

## Prompts for Gemini
Review: "Mode: MENTOR. Review BudgetServiceImpl, BudgetRedisDao and BudgetServiceImplTest. Don't change code. Check: is there an
@Transactional that breaks the undo? Does every test have @Test? Layer rules? Typos?"
Hint: "I am stuck on <one sentence>. Error: <paste 30 lines>. Give a hint, not the answer."


==================================================================
## FILE: PHASE-2-race-test.md
==================================================================

# PHASE 2 - THE RACE TEST (24-25 Nov, 2 days) - THE MOST IMPORTANT TEST OF THE PROJECT

Goal: an automated test with REAL Postgres and REAL Redis (Testcontainers) that fires 200 parallel reserves at a budget of 100 and
proves exactly 100 succeed and nothing is overspent. Mode: MENTOR (the race test is on my "write it by hand" list).

## Learn first (45 min)
Testcontainers; @ServiceConnection (Boot reads host/port from the container); ExecutorService, CountDownLatch (start gate),
AtomicInteger, Future; why a start gate matters (threads started one by one hide races).

## Files (budget-service/src/test/java/com/agentgate/budget/)
| File | Content |
|------|---------|
| support/AbstractIntegrationTest.java | @SpringBootTest @Testcontainers abstract class; static @Container @ServiceConnection PostgreSQLContainer<?>("postgres:16-alpine"); static @Container @ServiceConnection(name = "redis") GenericContainer<?>("redis:7-alpine").withExposedPorts(6379) |
| ReservationRaceTest.java (extends AbstractIntegrationTest) | tests below |
| src/test/resources/application-test.yml or properties on the test | spring.datasource.hikari.maximum-pool-size=30 so 200 threads do not starve |
| src/test/resources/docker-java.properties | only if Docker API version error: api.version=1.44 |
Flyway runs automatically on the empty Postgres container. The startup rebuild runner runs on an empty database (fine).
Note: budget-service has spring-kafka but no listener yet, so no Kafka container is needed in this phase. When the Kafka listener
is added (Phase 5) the integration tests need a Kafka container too.

## Test 1 - the race
1 create budget with unique tenant "race-"+UUID, limit 100 (call BudgetService.create).
2 ExecutorService with 200 threads; CountDownLatch startGate(1); AtomicInteger success, refused.
3 submit 200 tasks: each does startGate.await(); then budgetService.reserve(tenant, new ReserveRequest("act-"+i, 1));
  success++ on return; refused++ on BudgetExceededException; any other exception -> record it and fail the test.
4 startGate.countDown(); shutdown; awaitTermination(60 s).
5 assert success == 100, refused == 100.
6 assert Redis: redis.opsForHash().get("budget:"+tenant, "reserved") equals "100".
7 assert Postgres: reservationRepository.countByTenantIdAndStatus(tenant, HELD) == 100.
## Test 2 - undo under real conditions
create budget (100); reserve 10 with actionId "same" (ok); reserve 10 again with "same" -> exception; assert Redis reserved == "10"
(not 20) and exactly one HELD row.

## Optional experiment (strong for interviews and the README)
Temporarily replace the Lua call in BudgetRedisDao.reserve with separate HGET limit / used / reserved calls, a Java if, then HINCRBY.
Run the race test: it must FAIL (more than 100 successes). Restore Lua: green. Screenshot both runs. This proves the test can fail.

## Commands
```
mvn -B -pl budget-service test -Dtest=ReservationRaceTest
1..5 | ForEach-Object { mvn -q -B -pl budget-service test -Dtest=ReservationRaceTest; "run $_ exit=$LASTEXITCODE" }
mvn -B -pl budget-service test        # all budget tests
```
Expected: "Tests run: 2, Failures: 0" and five runs with exit 0. Docker Desktop must be running.

## Common errors
| Error | Fix |
|-------|-----|
| Could not find a valid Docker environment | start Docker Desktop and wait until ready |
| client version 1.xx is too old (min 1.44) | Fix A: docker-java.properties api.version=1.44; Fix B: testcontainers.version 1.21.4+ in parent pom |
| Test hangs | Hikari pool too small -> set maximum-pool-size 30 |
| success 100 but refused < 100 | another exception type (timeout); print exception classes |
| Passes alone, fails with others | shared data; use a unique tenant id per test |
| Intermittent failure | do NOT retry blindly; find the race (is something not atomic?) |

## Done when
[ ] race test green 5 times in a row  [ ] undo test green  [ ] (optional) saw it fail with the non-atomic version
[ ] screenshots saved in docs/images/  [ ] commit: "budget-service: race test (200 threads, exactly 100 succeed) and undo test"

## Interview answer
"I proved it with a test: 200 threads reserve 1 token on a budget of 100 using real Postgres and Redis. Exactly 100 succeed,
Redis shows 100 reserved and Postgres has 100 HELD rows. When I replaced the Lua script with separate reads and writes, the same
test overspent."

## Prompts
"Mode: MENTOR. Review my ReservationRaceTest and AbstractIntegrationTest. Is it really concurrent (latch)? Could it pass by luck?
Does it assert both Redis and Postgres? Is data shared between tests?"


==================================================================
## FILE: PHASE-3-idempotency.md
==================================================================

# PHASE 3 - IDEMPOTENCY (@Idempotent) (26-27 Nov, 2 days)

Goal: sending the same Idempotency-Key twice changes the budget only once; two equal requests 2 ms apart do not both run.
Mode: MENTOR (folder common/src/**/idempotency/ and budget-service are hints-only; I write the aspect).

## Learn first (45 min)
Spring AOP: aspect, pointcut, @Around, ProceedingJoinPoint, proxies (same mechanism as @Transactional, same self-invocation trap);
Redis SET key value NX EX seconds (Spring: opsForValue().setIfAbsent(key, value, Duration)); why clients retry.

## Algorithm (decision D10)
1 read header Idempotency-Key; missing -> MissingIdempotencyKeyException (400).
2 first = setIfAbsent("idem:"+key, "IN_PROGRESS", 30 s).
3 if not first: read value; IN_PROGRESS -> IdempotencyConflictException (409 "same request still running");
  otherwise it is the saved JSON of the first response -> deserialize to the method return type and RETURN it (method not run).
4 if first: try { result = pjp.proceed(); store JSON of result under the same key with TTL 24 h; return result; }
5 catch (Throwable t): delete the key (so the client can retry), rethrow.

## Files
| File | Content |
|------|---------|
| common/src/main/java/com/agentgate/common/idempotency/Idempotent.java | annotation: @Target(METHOD), @Retention(RUNTIME); long lockSeconds() default 30; long ttlSeconds() default 86400 |
| .../IdempotencyConflictException.java, MissingIdempotencyKeyException.java | extend RuntimeException |
| .../IdempotencyAspect.java | @Aspect @Component; ctor(StringRedisTemplate, ObjectMapper); @Around("@annotation(idempotent)") |
| budget-service/.../BudgetServiceApplication.java | @SpringBootApplication(scanBasePackages = {"com.agentgate.budget","com.agentgate.common"}) so Spring finds the aspect |
| budget-service/.../controller/BudgetController.java | @Idempotent on the reserve method; it must return the DTO (ReserveResponse) with @ResponseStatus, NOT ResponseEntity |
| budget-service/.../exception/GlobalExceptionHandler.java | IdempotencyConflictException -> 409; MissingIdempotencyKeyException -> 400 |
common/pom.xml already has optional deps: aop, data-redis, web (spring-boot-starter-*). budget-service has them itself.

## API snippets to check against the docs (VERIFY in official docs if unsure)
```java
ServletRequestAttributes a = (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
String key = a.getRequest().getHeader("Idempotency-Key");
Class<?> returnType = ((MethodSignature) pjp.getSignature()).getReturnType();
Boolean first = redis.opsForValue().setIfAbsent(redisKey, "IN_PROGRESS", Duration.ofSeconds(30));
String saved = redis.opsForValue().get(redisKey);
redis.opsForValue().set(redisKey, json, Duration.ofSeconds(86400));
redis.delete(redisKey);
String json = objectMapper.writeValueAsString(result);
Object again = objectMapper.readValue(saved, returnType);
```
Records (ReserveResponse) serialize/deserialize with Jackson. After this phase the reserve endpoint REQUIRES the header; the race
test calls the SERVICE directly, so it keeps working.

## Tests (IdempotencyTest extends AbstractIntegrationTest; @AutoConfigureMockMvc; MockMvc)
1 sameKeyTwice_changesBudgetOnce: budget 100; reserve 30 with key k1 twice -> both 201, SAME reservationId, Redis reserved "30", one HELD row.
2 differentKeys_changeBudgetTwice: k1,k2 with different actionIds -> reserved 60.
3 missingKey_returns400.
4 failedRequest_deletesKey: budget 10, reserve 50 with key k3 -> 409; redis.hasKey("idem:k3") is false.
5 sameKeyAtTheSameTime_runsOnce: two threads, key k4 -> reserved equals ONE amount (one may get 409 in progress).

## Commands
```
mvn -q -B install -pl common -DskipTests        # after any change in common
mvn -B -pl budget-service test
Call POST http://localhost:8082/budgets/idem1/reserve @{actionId="i-1";amount=30} @{"Idempotency-Key"="demo-1"}   # run twice
docker exec agentgate-redis redis-cli HGET budget:idem1 reserved ; docker exec agentgate-redis redis-cli TTL idem:demo-1
```

## Common errors
| Error | Fix |
|-------|-----|
| Aspect never runs | not scanned (scanBasePackages), annotation on a non-proxied call, or aop starter missing |
| budget cannot see new common classes | run mvn install -pl common |
| Second call returns 409 not the saved answer | first call never saved the result (order: proceed -> save -> return) |
| JsonMappingException when reading | return type not a record / no usable constructor |
| Key stays IN_PROGRESS | forgot delete in catch (30 s expiry is the safety net) |

## Done when
[ ] 5 tests green, race test still green  [ ] manual calls return same reservation id and reserved 30
[ ] commit: "common: @Idempotent aspect (Redis SET NX); budget reserve is idempotent"

## Interview answer
"Reserve needs an Idempotency-Key. The aspect does SET NX with a 30 second lock. A duplicate while the first is running gets 409.
After success I store the response for 24 hours so a retry gets the same answer. If the method fails I delete the key."

## Prompts
"Mode: MENTOR. Review IdempotencyAspect and IdempotencyTest. Don't change code. Look for race conditions, a key that is never deleted,
Jackson return type problems, and what happens when the method throws."


==================================================================
## FILE: PHASE-4-orchestrator-v1.md
==================================================================

# PHASE 4 - ORCHESTRATOR v1 (28-30 Nov, 3 days)

Goal: POST /actions on port 8083 runs one agent action from start to end (synchronously): save STARTED, ask Policy, reserve in Budget,
run a fake tool, store the final status. GET /actions/{id} shows it. Mode: MENTOR (orchestrator-service is hints-only; Flyway V1,
POM plugin and DTO records are [W] allowed).

## Learn first (45 min)
RestClient (Spring 6.1+): post()/get(), uri(), body(), retrieve(), body(Class); 4xx -> HttpClientErrorException (Conflict is a subclass);
why NOT to keep a DB transaction open during HTTP calls; Strategy pattern (tool modes); State pattern (action status).

## Already prepared
POM has spring-boot-maven-plugin; Flyway V1__create_orchestrator_tables.sql (actions, outbox) exists. You write the rest.

## application.yml (nested YAML)
server.port 8083; spring.application.name orchestrator-service; spring.datasource.url jdbc:postgresql://localhost:5433/orchestrator_db,
user/password agentgate; spring.jpa.hibernate.ddl-auto validate; custom keys agentgate.policy.base-url http://localhost:8081 and
agentgate.budget.base-url http://localhost:8082. (The pom contains spring-kafka: a Kafka warning in the log is fine until Phase 5.)

## Files (package com.agentgate.orchestrator; orchestrator-service/src/main/java/com/agentgate/orchestrator/)
| File | Content |
|------|---------|
| OrchestratorServiceApplication.java | @SpringBootApplication + main |
| entity/ActionStatus.java | enum STARTED, COMPLETED, FAILED, DENIED, NO_BUDGET |
| entity/Action.java | maps actions: UUID id, tenantId, agentId, tool, Map<String,Object> input (@JdbcTypeCode(SqlTypes.JSON)), status, UUID reservationId, long estimatedCost, Long actualCost, String failureReason, Instant createdAt, updatedAt. ctor creates id, STARTED, timestamps. State methods (no setters): markDenied(), markNoBudget(), markReserved(UUID), markCompleted(long), markFailed(String); each updates updatedAt |
| repository/ActionRepository.java | JpaRepository<Action, UUID> |
| dto/CreateActionRequest.java [W] | record(@NotBlank tenantId, agentId, tool; @Positive long estimatedCost; Map<String,Object> input nullable) |
| dto/ActionResponse.java [W] | record(UUID id, tenantId, agentId, tool, String status, Long actualCost, String failureReason, Instant createdAt) |
| client/dto/CheckRequest, CheckResponse, ReserveRequest, ReserveResponse [W] | COPIES of the Policy / Budget records (decision D11) |
| client/PolicyClient.java | @Component; RestClient with policy base URL; boolean isAllowed(tenant, agent, tool) -> POST /policies/check |
| client/BudgetClient.java | @Component; Optional<ReserveResponse> reserve(tenantId, actionId, amount): POST /budgets/{tenant}/reserve with header Idempotency-Key = actionId; catch HttpClientErrorException.Conflict -> Optional.empty() |
| config/RestClientConfig.java | two RestClient beans from the injected RestClient.Builder with the two base URLs |
| tool/ToolRunner.java, ToolResult.java, ToolFailedException.java | interface ToolResult run(Action); record ToolResult(long realCost) |
| tool/FakeToolRunner.java | input.simulate: none -> sleep 200 ms, cost = estimate; VARIABLE_COST -> cost 50-100 % of estimate; SLOW_3S -> sleep 3000 ms; HTTP_500 -> throw ToolFailedException |
| service/ActionStateService.java (+Impl) | small @Service, @Transactional methods: create(request), markDenied(id), markNoBudget(id), markReserved(id, reservationId), markCompleted(id, cost), markFailed(id, reason), get(id) |
| service/ActionService.java + ActionServiceImpl.java | facade (flow below); NOT one big @Transactional |
| controller/ActionController.java | POST /actions 201 -> ActionResponse; GET /actions/{id} 200 |
| exception/ActionNotFoundException, GlobalExceptionHandler | 404 and validation 400 as ProblemDetail |

WARNING: ActionStateService is a SEPARATE bean on purpose. If you call @Transactional methods with this.method() in the same class,
the annotation is ignored (self-invocation trap), and a big @Transactional on start() would hold a DB connection during HTTP calls.

## Flow in ActionServiceImpl.start
```
1 stateService.create(request)                          // STARTED
2 allowed = policyClient.isAllowed(...)  -> false: markDenied, return
3 reservation = budgetClient.reserve(tenant, id.toString(), estimate) -> empty: markNoBudget, return
  stateService.markReserved(id, reservation.reservationId())
4 try { result = toolRunner.run(action); actual = min(result.realCost(), estimate) (D15; log if more); markCompleted(id, actual) }
  catch (ToolFailedException e) { markFailed(id, e.getMessage()) }
5 return ActionResponse (reload)
```
In v1 the reservation stays HELD after COMPLETED / FAILED: committing or refunding needs Kafka (Phase 5).

## Unit tests (ActionServiceImplTest; Mockito mocks PolicyClient, BudgetClient, ToolRunner, ActionStateService)
1 start_policyDenies_marksDenied: budget client never called; markDenied called.
2 start_noBudget_marksNoBudget: reserve returns empty; tool runner never called.
3 start_toolFails_marksFailed. 4 start_happyPath_completes: cost 32, estimate 50 -> markCompleted(id, 32).
5 start_costAboveEstimate_capped: tool cost 80, estimate 50 -> markCompleted(id, 50).

## End-to-end manual test (Policy 8081, Budget 8082, Orchestrator 8083 running; containers up)
```
Call POST http://localhost:8081/policies @{tenantId="e2e";agentId="bot";tool="send_email";effect="ALLOW"}
Call POST http://localhost:8082/budgets  @{tenantId="e2e";totalLimit=300}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50;input=@{simulate="VARIABLE_COST"}}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50;input=@{simulate="HTTP_500"}}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="delete_data";estimatedCost=10}
```
Expected statuses: COMPLETED (actual 50), COMPLETED (actual 25-50), FAILED (reason set), DENIED (no reservation row for it).
Check: `docker exec agentgate-postgres psql -U agentgate -d orchestrator_db -c "select tool,status,estimated_cost,actual_cost,failure_reason from actions order by created_at"`.

## Common errors
| Error | Fix |
|-------|-----|
| Connection refused 8081/8082 | start Policy / Budget |
| Budget answers 400 missing Idempotency-Key | BudgetClient must send the header (action id) |
| HttpClientErrorException$Conflict escapes | catch it in BudgetClient, return Optional.empty() |
| wrong column type [input] | missing @JdbcTypeCode(SqlTypes.JSON) on the map |
| Status stays STARTED | @Transactional ignored (self-invocation) or exception swallowed |

## Done when
[ ] 5 tests green  [ ] 4 scenarios as expected  [ ] GET unknown id -> 404  [ ] commit in 2-3 small commits
## Interview answer
"The Orchestrator is the facade for one action: it saves STARTED, asks Policy, reserves budget, runs the tool and stores the final
status. I never hold a database transaction while waiting for HTTP; every state change is its own short transaction."
## Prompts
"Mode: MENTOR. Review ActionServiceImpl, ActionStateService, BudgetClient and ActionServiceImplTest. Don't change code. Is a
transaction open during an HTTP call? Is there a self-invocation trap? Is the 409 handled? Layer rules?"


==================================================================
## FILE: PHASE-5-kafka-commit-refund.md
==================================================================

# PHASE 5 - OUTBOX, KAFKA, COMMIT AND REFUND (2-6 Dec, 5 days)

Goal: when an action finishes, the Orchestrator writes the event into the outbox table IN THE SAME DB TRANSACTION as the final status;
a poller sends it to Kafka (topic action-events, key = tenantId); the Budget Service reads it and turns the HELD reservation into
COMMITTED (real cost) or REFUNDED. Duplicates do nothing. Mode: MENTOR for outbox poller, Kafka listeners and Budget logic (my
"write by hand" list); [W] for compose/config/SQL.

NOTE FOR GEMINI: Spring Kafka / Testcontainers details change between versions. Where marked VERIFY, check the official docs for
Spring Boot 3.5.6 (Spring Kafka 3.3.x) before answering, and say so if unsure.

## Learn first (1.5 hours)
Kafka basics: topic, partition, key, consumer group, offset, ack; KafkaTemplate.send(topic, key, value) returns a CompletableFuture;
@KafkaListener; DefaultErrorHandler + ExponentialBackOff + DeadLetterPublishingRecoverer; Transactional Outbox pattern;
SELECT ... FOR UPDATE SKIP LOCKED (lets 3 copies of the Orchestrator poll without sending an event 3 times).

## Step 1 - Outbox rows (Orchestrator)
| File | Content |
|------|---------|
| entity/OutboxEvent.java | maps outbox: UUID id (= the eventId), UUID aggregateId (action id), String tenantId, String eventType, String payload (JSONB as JSON text, @JdbcTypeCode(SqlTypes.JSON)), Instant createdAt, Instant sentAt |
| repository/OutboxRepository.java | JpaRepository<OutboxEvent, UUID>; native query for the poller (step 2) |
| ActionStateService (change) | markCompleted and markFailed save the Action AND an OutboxEvent in the SAME @Transactional method |
Event envelope (store as the payload column; the poller sends exactly this JSON as the Kafka value):
```
{ "eventId":"<outbox id>", "eventType":"ActionCompleted", "occurredAt":"<ISO instant>",
  "payload": {"actionId":"...","tenantId":"...","reservationId":"...","realCost":32} }
{ ... "eventType":"ActionFailed", "payload": {"actionId":"...","tenantId":"...","reservationId":"...","reason":"..."} }
```
DENIED and NO_BUDGET write NO event (nothing was reserved). Put the envelope classes (records) in common/src/main/java/com/agentgate/common/event/.

## Step 2 - Outbox poller (Orchestrator)
- @EnableScheduling on a config class. A @Component OutboxPoller with a @Scheduled(fixedDelay = 500) method that calls a @Service
  method (do NOT put the transaction on the scheduled method of the same class: self-invocation). The service method is @Transactional:
  1 select up to 50 unsent rows: native query `SELECT * FROM outbox WHERE sent_at IS NULL ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED`
    (@Query(nativeQuery = true) returning List<OutboxEvent>).
  2 for each row: kafkaTemplate.send("action-events", row.getTenantId(), row.getPayload()).get(5, TimeUnit.SECONDS)  (wait for the ack)
  3 row.markSent(Instant.now()).  If send fails, the exception rolls back: sent_at stays null and the row is retried (at-least-once).
- Producer config (application.yml): spring.kafka.bootstrap-servers localhost:9092; producer acks all; properties enable.idempotence true;
  key/value serializer StringSerializer.
- Topics: @Bean NewTopic via TopicBuilder.name("action-events").partitions(3).replicas(1).build() (also "action-events.DLT").
- Delivery is AT LEAST ONCE, so the consumer MUST ignore duplicates (Step 3).

## Step 3 - Budget listener (commit / refund)
| File | Content |
|------|---------|
| config/KafkaConfig.java | consumer props (below), DefaultErrorHandler bean (Step 4) |
| messaging/BaseEventListener.java | abstract class, Template Method: final void onMessage(String json): parse envelope; in ONE transaction: if processed_events has eventId -> return; handle(envelope); insert processed_events(eventId). protected abstract void handle(...) |
| messaging/ActionEventListener.java | extends BaseEventListener; @KafkaListener(topics = "action-events", groupId = "budget-service"); handle: ActionCompleted -> commit; ActionFailed -> refund; other types ignored |
| entity/ProcessedEvent + repository | maps processed_events (eventId PK) |
| entity/Reservation (change) | no new setters needed if you use conditional UPDATE queries (D18) |
| repository/ReservationRepository (change) | @Modifying @Query("update Reservation r set r.status = :to, r.actualCost = :cost where r.id = :id and r.status = :from") int transition(...) - the int is the number of rows changed |
| service/ReservationLifecycleService (+Impl) | @Transactional commit(reservationId, actualCost) / refund(reservationId); see logic below |
Commit logic (D18, D19):
```
commit(reservationId, actualCost):
   r = reservationRepository.findById(...)           // to know tenant and estimate
   cost = min(actualCost, r.estimatedAmount)         // D15
   changed = transition(id, from HELD, to COMMITTED, cost)
   if (changed == 0) { log "already processed or expired"; return }      // late / duplicate: no effect
   budget row: used += cost  (load Budget, update; @Version protects it; retry on OptimisticLockException)
   AFTER the DB commit (TransactionSynchronizationManager.registerSynchronization afterCommit): Redis HINCRBY reserved -estimate, HINCRBY used +cost
refund(reservationId): transition HELD -> REFUNDED (cost null); after commit: Redis HINCRBY reserved -estimate
```
Why conditional updates: commit, refund and the cleanup job can race. Only one can move HELD -> something; the others see 0 rows and do nothing.
Why Redis after commit: if Redis fails after the DB commit, the startup rebuild repairs the drift (D19); never change Redis before the DB commits.
Consumer config (application.yml): spring.kafka.consumer.group-id budget-service; auto-offset-reset earliest; key/value StringDeserializer.
Parsing: ObjectMapper -> envelope record; keep the handler small. Late event for an EXPIRED reservation: transition returns 0 -> log and skip.

## Step 4 - Retries and dead letter topic
```java
@Bean
DefaultErrorHandler errorHandler(KafkaTemplate<String,String> template) {   // VERIFY generic types in the docs
    var recoverer = new DeadLetterPublishingRecoverer(template);            // default target topic: <original>.DLT
    var backOff = new ExponentialBackOffWithMaxRetries(3);
    backOff.setInitialInterval(500); backOff.setMultiplier(2.0);
    return new DefaultErrorHandler(recoverer, backOff);
}
```
Spring Boot applies a CommonErrorHandler bean to the listener container factory (VERIFY in docs). A message that fails 3 times (for example
invalid JSON) goes to action-events.DLT. Do NOT put business-rule rejections (like "already processed") through the error handler.

## Docker / commands
```
docker compose up -d ; docker compose ps
docker exec agentgate-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
docker exec agentgate-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic action-events --from-beginning --max-messages 5
docker exec agentgate-postgres psql -U agentgate -d orchestrator_db -c "select event_type,tenant_id,sent_at from outbox order by created_at"
docker exec agentgate-postgres psql -U agentgate -d budget_db -c "select status,actual_cost from reservations"
docker exec agentgate-redis redis-cli HGETALL budget:e2e
```

## Tests
- Orchestrator: after a COMPLETED action there is exactly ONE outbox row (sent_at null until the poller runs); DENIED writes none.
- Budget (Testcontainers Postgres + Redis + Kafka): AbstractIntegrationTest gets a Kafka container, `@ServiceConnection` on KafkaContainer
  (VERIFY: class org.testcontainers.kafka.KafkaContainer with image apache/kafka:3.9.1 in the Testcontainers version Boot manages).
  Tests: (1) send an ActionCompleted JSON to action-events with KafkaTemplate -> Awaitility until reservation COMMITTED, actual_cost set,
  Redis reserved decreased, used increased; (2) send the SAME eventId twice -> budget changes once; (3) ActionFailed -> REFUNDED, Redis
  reserved back; (4) invalid JSON -> a record appears on action-events.DLT after 3 tries (a test KafkaConsumer on the DLT topic).
- End-to-end by hand: run the Phase 4 scenario; after a second, `HGETALL budget:e2e` shows used = sum of actual costs and reserved = 0 for finished actions.

## Common errors
| Error | Fix |
|-------|-----|
| Events sent twice | expected (at-least-once); processed_events + conditional update must make it harmless |
| Poller sends nothing | @EnableScheduling missing; or rows locked by another poller (SKIP LOCKED just skips them) |
| Listener does not receive | group-id / topic name typo; topic not created; auto-offset-reset |
| Same tenant out of order | message key must be tenantId |
| Tests: Kafka not reachable | no Kafka container in the test; or wrong bootstrap property |
| Budget used > total | cost not capped to estimate; check D15 |
| Listener throws on late event | use conditional update and return, do not throw |

## Done when
[ ] outbox row written in the same transaction  [ ] poller publishes with key tenantId  [ ] commit and refund work through Kafka
[ ] duplicates do nothing (test)  [ ] DLT test  [ ] STATE.md  [ ] commits: "orchestrator: outbox + poller", "budget: Kafka listener commit/refund"

## Interview answers
"Kafka down while saving? I use the Outbox: the action and the event are saved in one DB transaction, and a poller sends it later,
so the event is never lost. Delivery is at-least-once, so the consumer stores each eventId in processed_events and uses conditional
status updates, which makes duplicates harmless."
"Why SKIP LOCKED? So three copies of the Orchestrator can poll the same table without sending an event three times."

## Prompts
"Mode: MENTOR. Review my OutboxPoller, ActionEventListener and ReservationLifecycleService. Don't change code. Is any Redis change done
before the DB commit? Is there a path where an event is processed twice with an effect? Is the transaction boundary on a different bean
from the scheduled method?"


==================================================================
## FILE: PHASE-6-saga-cleanup-audit.md
==================================================================

# PHASE 6 - SAGA FAILURE PATH, CLEANUP JOB, AUDIT (7-11 Dec, 5 days)

Goal: prove the Saga: a failed tool refunds the budget; a never-finished hold is freed after 5 minutes; poison messages land on the
dead letter topic; an audit log with a hash chain per tenant detects edits. Mode: MENTOR for Saga/cleanup/audit logic; [W] for SQL
migrations and DTOs. The Saga test is one of the two must-have proofs.

## Learn first (1 hour)
Saga (compensation instead of 2PC); Awaitility (await().atMost(...).untilAsserted(...)); @Scheduled; SHA-256 hash chains
(java.security.MessageDigest); advisory locks in Postgres (pg_advisory_xact_lock).

## Step 1 - Failure path
- FakeToolRunner: new input.simulate value (or a configurable failure rate): 10 % of normal calls throw ToolFailedException
  (agentgate.tool.failure-rate in application.yml; default 0.0 for tests, 0.1 for the demo/k6).
- The Phase 5 flow already turns FAILED into ActionFailed -> REFUNDED. Verify end to end: run a HTTP_500 action; the reservation becomes
  REFUNDED and Redis reserved returns to the previous value.
- Real cost rule (D15): COMPLETED with cost 32 on estimate 50 -> committed 32, free 18 returns to the tenant automatically.

## Step 2 - Cleanup job (budget-service)
| File | Content |
|------|---------|
| repository/ReservationRepository | List<Reservation> findTop100ByStatusAndExpiresAtBefore(ReservationStatus, Instant) |
| service/ReservationExpiryService (+Impl) | @Transactional expire(id): changed = transition(id, HELD -> EXPIRED) (D18); if changed == 1 register afterCommit Redis HINCRBY reserved -estimate |
| messaging or job/ExpiryJob.java | @Component with @Scheduled(fixedDelay = 60_000) calling a service method that loops findTop100... and expires each one (one transaction per reservation) |
| config | @EnableScheduling (one place); property agentgate.reservation.hold-minutes = 5 (the Reservation constructor uses 5 today; make it configurable) |
Rules: expiry must NOT double-release when a late commit arrives: both use the conditional update; the loser sees 0 rows.
Tests: create a reservation with expiresAt in the past (insert directly with the repository in the test or use a 1-second hold), run the job
method, assert status EXPIRED and Redis reserved decreased exactly once; run it twice -> still once.

## Step 3 - Saga test (budget-service, Awaitility)
In the Budget integration test class (Testcontainers Postgres + Redis + Kafka):
1 create budget 100; reserve 50 for action X (HELD, Redis reserved 50).
2 publish an ActionFailed envelope for X's reservation to action-events (KafkaTemplate in the test).
3 await().atMost(15, SECONDS).untilAsserted(...): reservation status REFUNDED; Redis reserved "0"; budget available 100.
4 publish the SAME event again -> nothing changes (idempotent).
This is "if the tool fails, the budget is refunded". Name: SagaRefundTest.
Optional cross-service test (manual or scripted): start Policy, Budget, Orchestrator and run scripts/e2e.ps1 with a HTTP_500 action.

## Step 4 - Dead letter test
Publish a non-JSON string to action-events with key "t1"; await a record on action-events.DLT (test KafkaConsumer, poll with timeout 20 s).
Check the record keeps the original payload and exception headers (kafka_dlt-exception-message, VERIFY header names in docs).

## Step 5 - Audit consumer with hash chain (orchestrator-service) - CUT-ABLE
Flyway V2__audit_log.sql [W]:
```
CREATE TABLE audit_log (
  event_id UUID PRIMARY KEY, tenant_id VARCHAR(64) NOT NULL, event_type VARCHAR(64) NOT NULL, payload JSONB NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now(), prev_hash CHAR(64) NOT NULL, curr_hash CHAR(64) NOT NULL);
CREATE INDEX idx_audit_tenant_received ON audit_log (tenant_id, received_at);
```
Insert-only (no update/delete in code; optionally a trigger that raises an exception on UPDATE/DELETE).
Consumer: @KafkaListener(topics = "action-events", groupId = "audit"): in a transaction take pg_advisory_xact_lock(hashtext(tenantId)),
read the last curr_hash for the tenant (or 64 zeros), compute curr_hash = SHA-256(prev_hash + eventId + eventType + payload text), insert.
Duplicate eventId -> primary key violation -> ignore (idempotent). One chain PER TENANT; Kafka key = tenantId keeps order per tenant.
GET /audit/verify?tenantId=...: walk the chain in order, recompute every hash, return {valid: true/false, brokenAt: eventId}.
HONEST LIMIT (say it in interviews): a person with full DB access can rebuild the whole chain. Mitigation: log the latest hash of each
tenant every hour (a @Scheduled job writing to the application log).
Test: insert 3 events -> verify true; change one payload directly with SQL -> verify false at that event.

## Commands
```
mvn -B -pl budget-service test -Dtest=SagaRefundTest
mvn -B -pl budget-service test
docker exec agentgate-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic action-events.DLT --from-beginning --max-messages 3
docker exec agentgate-postgres psql -U agentgate -d budget_db -c "select status,count(*) from reservations group by status"
```

## Common errors
| Error | Fix |
|-------|-----|
| Expiry frees twice | not using the conditional update (D18) |
| Awaitility times out | wrong group id / topic; the listener threw; check logs for the first exception |
| DLT empty | error handler not registered, or exception not retried (non-retryable exceptions skip retries; VERIFY) |
| Audit chain breaks under load | no per-tenant lock; two threads read the same prev_hash |
| Hash differs after reload | payload text re-serialised differently; hash the stored text, not a re-built object |

## Done when
[ ] Saga refund test green  [ ] expiry job test green  [ ] DLT test green  [ ] (optional) audit verify works
[ ] README note: "money is always committed, refunded or freed"  [ ] STATE.md + commits
## Interview answers
"If the tool fails after the budget is held, the Orchestrator emits ActionFailed and the Budget Service refunds. If nobody finishes, a
cleanup job frees the hold after 5 minutes. Commit, refund and expiry use a conditional update, so only one of them can win."
"The audit log is a hash chain per tenant. It detects edits, but someone with full database access could rebuild the chain, so I also
log the latest hash every hour."
## Prompts
"Mode: MENTOR. Review ExpiryJob, ReservationExpiryService and SagaRefundTest. Don't change code. Can expiry and a late commit both
change Redis? Is there one transaction per reservation? Does the test really wait with Awaitility?"


==================================================================
## FILE: PHASE-7-resilience.md
==================================================================

# PHASE 7 - RESILIENCE (12-14 Dec, 3 days)

Goal: when Policy or Budget is slow or down, the Orchestrator fails fast with a clear answer, retries safely, and never leaves money
held by mistake. Mode: MENTOR (orchestrator-service); config files [W].

NOTE FOR GEMINI: Resilience4j + Spring Boot 3.5 setup has two ways. VERIFY the artifact names and property names in the official
Resilience4j and Spring Cloud CircuitBreaker docs before answering. Do not guess.

## Learn first (1 hour)
Timeout vs retry vs circuit breaker (what each protects against); exponential backoff; closed / open / half-open; why retries need
idempotency; fallback vs fail fast; HTTP 503 with Retry-After.

## Key insight (write it in the README)
Retrying "reserve" is SAFE because the Idempotency-Key is the action id: if the first call actually succeeded but the answer was lost,
the retry returns the same reservation instead of reserving twice (D20). Retrying the POLICY check is safe because it is read-only.

## Step 1 - Timeouts (do this first; it is the most valuable part)
Set connect and read timeouts on the RestClient (VERIFY the factory class in Spring Framework 6.2 docs: for example
JdkClientHttpRequestFactory with setReadTimeout, or SimpleClientHttpRequestFactory). Suggested: connect 1 s, read 3 s for Policy, 3 s for Budget.
A timeout becomes an exception handled like "service unavailable".

## Step 2 - Retry with backoff
Retry only transient errors (connection refused, timeout, 502/503/504), NOT 4xx. 3 attempts, 200 ms start, x2 backoff.
Policy check and Budget reserve (same Idempotency-Key) may be retried. Never retry the tool run.

## Step 3 - Circuit breaker
Separate breaker per dependency ("policy", "budget"). Suggested: slidingWindowSize 10, failureRateThreshold 50, waitDurationInOpenState 10 s,
permittedNumberOfCallsInHalfOpenState 3. Two integration options (choose ONE after reading the docs; the pom has
spring-cloud-starter-circuitbreaker-resilience4j):
 A programmatic: inject CircuitBreakerFactory; circuitBreakerFactory.create("policy").run(supplier, fallback).
 B annotations: @CircuitBreaker / @Retry from io.github.resilience4j.* - needs the resilience4j-spring-boot3 artifact and spring-boot-starter-aop (VERIFY version).
Where: wrap the calls inside PolicyClient and BudgetClient (the clients, not the service), so the Saga code stays readable.

## Step 4 - What the Orchestrator does when a dependency is down
| Situation | Result |
|-----------|--------|
| Policy unavailable (open breaker / timeout after retries) | action FAILED, reason "policy unavailable"; NOTHING reserved yet; HTTP 503 ProblemDetail with Retry-After |
| Budget unavailable at reserve | action FAILED, reason "budget unavailable"; the reserve MAY have succeeded: the retry with the same key already handled it; if still unknown the 5 minute expiry frees any hold |
| Tool fails | FAILED + ActionFailed -> refund (Phase 5-6) |
Decision: a new endpoint-level error handler maps a DependencyUnavailableException to 503. Document it as D21 in CORE-CONTEXT.

## Step 5 - Chaos test (manual, write results in docs/notes/chaos.md)
```
# start Policy, Budget, Orchestrator in IntelliJ; Docker up
1 baseline: Call POST /actions ... -> COMPLETED
2 stop the Policy app (IntelliJ stop button)
3 send 10-15 actions quickly: first few take up to the timeout, then the breaker OPENS: answers become fast 503
4 start Policy again; after waitDurationInOpenState the breaker goes half-open, then closed: actions COMPLETED again
5 check: no reservation stuck HELD for DENIED/FAILED-policy actions:  select status,count(*) from reservations group by status
6 repeat with Budget stopped
```
Check breaker state via actuator: GET http://localhost:8083/actuator/health (add management.endpoints.web.exposure.include=health,info and
management.health.circuitbreakers.enabled=true; VERIFY property names).

## Automated tests (keep small)
Unit test with Mockito: PolicyClient throws a connection exception 3 times -> ActionServiceImpl marks FAILED with the right reason and never calls the budget client.
Optional WireMock test (add dependency only if you decide to; note in docs/next.md otherwise).

## Common errors
| Error | Fix |
|-------|-----|
| Annotations do nothing | missing aop starter / self-invocation (call goes through the Spring proxy only from another bean) |
| Breaker never opens | calls not wrapped, or exceptions ignored by config, or too few calls (minimumNumberOfCalls) |
| Retries make load worse | retry only transient errors; keep backoff; breaker opens after repeated failure |
| Double reservation after retry | Idempotency-Key not sent, or different key per attempt (must be the action id) |

## Done when
[ ] timeouts, retry, breaker in place  [ ] chaos test notes written  [ ] unit test for "policy unavailable"  [ ] STATE.md + commit
## Interview answer
"I set timeouts, then retries with backoff for transient errors, then a circuit breaker per dependency. Retrying reserve is safe because the
idempotency key is the action id. If Policy is down, the breaker opens and the API answers 503 quickly instead of piling up threads."
## Prompts
"Mode: MENTOR. Review PolicyClient and BudgetClient resilience config. Don't change code. Which errors are retried? Is anything non-idempotent
retried? What state is the action in after each failure? Are the artifact names correct for Spring Boot 3.5.6?"


==================================================================
## FILE: PHASE-8-auth-gateway.md
==================================================================

# PHASE 8 - AUTH SERVICE AND GATEWAY (16-21 Dec, 6 days) - Tier 1 first, Tier 2 only if time is left

Goal: agents get a SMALL token (not the user's full token); every service accepts only valid tokens; the Policy check compares the
token's agent with the agentId in the request; the Gateway is the single front door with a rate limit. Mode: MENTOR for
auth-service/src/**/config/ (token exchange configuration is my hand-written file); [W] for POMs, SQL, routes/yml.
This is my real strength area (OAuth 2.0, token exchange RFC 8693 from my WSO2 work), so I want to understand every line.

NOTE FOR GEMINI: Spring Authorization Server APIs change a lot between versions. Always say which version you assume (Boot 3.5.6 manages
Spring Authorization Server 1.5.x - VERIFY in the docs) and say NOT SURE when you are. Use the official reference "Spring Authorization
Server" (spring.io) and the "OAuth 2.0 Token Exchange" section.

## The token model (decision D22)
Token for an agent (JWT): sub = user id; act = { "sub": "<agentId>" } (RFC 8693 actor claim); scope = a NARROWER list than the user's
(user: read write; agent: read); tenant_id = "<tenant>"; short expiry (5-15 min). Policy checks act.sub == agentId in the request, so one
agent cannot pretend to be another.

## Tier 1 (do first, about 3 days) - simple and safe
1 auth-service (port 9100, NOT 9000: wedmatch uses it): Spring Authorization Server + JDBC (auth_db). Flyway: users table + the standard
  authorization-server tables (oauth2_registered_client, oauth2_authorization, oauth2_authorization_consent; copy the SQL from the
  library's classpath schema files - VERIFY paths in the docs). [W] for the SQL.
2 Registered clients: one client per agent (client_credentials) AND a "user" login (authorization_code or password-like test flow is
  out of scope; use client_credentials for users too, or a simple /login that issues a user token - choose the simplest that works).
3 Token customizer (auth-service/src/**/config/, I write it): OAuth2TokenCustomizer<JwtEncodingContext> adds tenant_id and act.sub for agent clients.
4 GET /oauth2/jwks works (public keys).
5 Resource servers: add spring-boot-starter-oauth2-resource-server to policy, budget, orchestrator;
  spring.security.oauth2.resourceserver.jwt.jwk-set-uri: http://localhost:9100/oauth2/jwks (or issuer-uri; VERIFY).
  SecurityFilterChain per service (Spring Security 6 lambda DSL): authorizeHttpRequests: /actuator/health and /swagger-ui/** /v3/api-docs/**
  permitAll; everything else authenticated; scopes: GET needs SCOPE_read, POST needs SCOPE_write (decide and note it in D22).
6 Policy check: @AuthenticationPrincipal Jwt jwt; read act claim map (jwt.getClaimAsMap("act")); if act.sub != request.agentId -> 403 ProblemDetail.
  tenantId in the request must equal the token's tenant_id (D14 replaced): never trust the body.
7 Service to service: Orchestrator forwards the caller's Authorization header to Policy and Budget (token relay) - simplest. (Alternative later: its own client_credentials token.)
8 Tests: no token -> 401; token with wrong tenant -> 403; wrong act.sub -> 403; valid token -> 200. Use spring-security-test jwt() request post processor
  (MockMvc) in unit/slice tests; real end-to-end with a token from the Auth Service by hand.
Commands:
```
Call POST http://localhost:9100/oauth2/token  (client_credentials with HTTP Basic client id/secret; VERIFY the form fields)
curl.exe -s -u agent-bot:secret -d "grant_type=client_credentials&scope=read" http://localhost:9100/oauth2/token
# decode the JWT payload at jwt.io (only for local dev tokens) or with PowerShell base64 on the middle part
Call GET http://localhost:9100/oauth2/jwks
```

## Tier 1b - Gateway (about 2 days)
gateway-service (port 8080; Spring Cloud Gateway on WebFlux; POM has spring-cloud-starter-gateway-server-webflux, oauth2-resource-server, data-redis-reactive).
Routes in application.yml: /api/actions/** -> http://localhost:8083 (StripPrefix=1), /api/policies/** -> 8081, /api/budgets/** -> 8082
(VERIFY predicate/filter property format for Spring Cloud 2025.0 in the docs). JWT validation at the edge (reactive resource server config,
SecurityWebFilterChain). Rate limit: RequestRateLimiter filter with RedisRateLimiter (replenishRate 20, burstCapacity 40) and a KeyResolver bean
returning the agent id (jwt act.sub) from ReactiveSecurityContextHolder; Redis host localhost port 6380. Test: send 100 quick requests ->
HTTP 429 appears; Redis key names are request_rate_limiter.{key}.tokens (VERIFY).
Gateway is reactive (WebFlux): do NOT mix Spring MVC code there.

## Tier 2 (only if time is left; cut first) - real token exchange
Spring Authorization Server supports the OAuth 2.0 Token Exchange grant (RFC 8693) in recent versions (VERIFY the version that added it and
the config class names). Flow: user token (subject_token) + agent identity (actor_token or client authentication) -> new token with a narrower
scope and act.sub. Request fields: grant_type=urn:ietf:params:oauth:grant-type:token-exchange, subject_token, subject_token_type=urn:ietf:params:oauth:token-type:access_token,
scope. Time-box: 4 days total. If it does not work: FALLBACK = a small custom endpoint POST /token/exchange in auth-service that validates the incoming JWT
and issues a narrower JWT with act.sub; write it in the README as a documented decision.

## Common errors
| Error | Fix |
|-------|-----|
| 401 on every call | wrong jwk-set-uri/issuer, Auth Service not running, clock skew, token expired |
| 403 | missing scope authority (SCOPE_read) or act.sub mismatch |
| Gateway 429 immediately | key resolver returns empty key or the same key for all; replenishRate too low |
| Auth port conflict | 9000 is wedmatch; use 9100 |
| javax / WebSecurityConfigurerAdapter in answers | wrong version; ask for the Spring Security 6 lambda DSL |
| Jwt claim "act" is a map | use getClaimAsMap, not getClaimAsString |

## Done when
[ ] Tier 1: 401 without token, 403 for wrong agent/tenant, 200 for valid  [ ] Gateway routes + JWT + rate limit (429 demo)
[ ] (optional) token exchange or documented fallback  [ ] D14 replaced by the token's tenant_id  [ ] STATE.md + commits
## Interview answer
"An agent never gets the user's full token. It gets a smaller token: sub is the user, act.sub is the agent, the scope is narrower. Services check
the signature with the Auth Service's public keys (JWKS) and Policy checks that the agent in the token is the agent in the request."
## Prompts
"Mode: MENTOR. Explain RFC 8693 token exchange with a tiny example, then give a hint for my token customizer. I write the config class. Say which
Spring Authorization Server version you assume."


==================================================================
## FILE: PHASE-9-observability.md
==================================================================

# PHASE 9 - OBSERVABILITY (22-24 Dec, 3 days) - CUT-ABLE (cut this phase first if behind)

Goal: one Grafana dashboard (requests per second, p99 latency, budget left, circuit breaker state) and a trace that follows one action across
services. Mode: WRITE is allowed for almost everything here (infra/ config, compose, dashboards are "AI writes, I read").
I must still be able to explain: what a metric, a trace and a log are, and what p99 means.

NOTE FOR GEMINI: Property names for tracing/OTLP changed across Spring Boot versions. VERIFY against the Spring Boot 3.5 reference
("Observability" and "Metrics" chapters). Do not mix Boot 2 properties.

## Learn first (45 min)
Metrics (numbers over time) vs traces (one request across services) vs logs (events). Micrometer (metrics facade), Prometheus (pulls /actuator/prometheus),
Grafana (dashboards), OpenTelemetry (tracing standard), Tempo (stores traces). Percentiles: p99 = 99 % of requests are faster than this.

## Step 1 - In every service (policy, budget, orchestrator, later gateway/auth)
Dependencies [W]: micrometer-registry-prometheus, micrometer-tracing-bridge-otel, opentelemetry-exporter-otlp (spring-boot-starter-actuator already present).
application.yml:
```
management.endpoints.web.exposure.include: health,info,prometheus
management.metrics.distribution.percentiles-histogram.http.server.requests: true
management.tracing.sampling.probability: 1.0            # demo only; lower in real life
management.otlp.tracing.endpoint: http://localhost:4318/v1/traces      # VERIFY property name for Boot 3.5
logging.pattern.correlation: "[${spring.application.name:},%X{traceId:-},%X{spanId:-}] "   # VERIFY
spring.threads.virtual.enabled: true                     # virtual threads (plan item)
```
Check: GET http://localhost:8082/actuator/prometheus shows http_server_requests_seconds_bucket.

## Step 2 - Custom metrics (budget-service; I write the Java, MENTOR)
A Micrometer Gauge for the demo tenant: budget_available{tenant="acme"} read from Redis (limit - used - reserved). Counters:
budget_reserve_total{result="ok|refused"}. Keep tenant cardinality low (do not tag by every tenant in production; say this in the README).
Circuit breaker metrics come from Resilience4j automatically (resilience4j_circuitbreaker_state) when the Micrometer integration is on (VERIFY).

## Step 3 - docker-compose additions [W] (append services; do not change existing ones)
prometheus (image prom/prometheus), grafana (grafana/grafana), tempo (grafana/tempo) with OTLP receivers on 4317/4318.
Services run on the HOST (IntelliJ), so Prometheus scrapes host.docker.internal:8081/8082/8083 (works on Docker Desktop).
Ports must not clash: Grafana host 3000, Prometheus 9090, Tempo 3200; avoid wedmatch ports (9000, 1025, 8025, 5432, 6379).
Files [W]: infra/prometheus.yml (scrape_configs with metrics_path /actuator/prometheus), infra/tempo.yml,
infra/grafana/provisioning/datasources/ds.yml (Prometheus + Tempo), infra/grafana/provisioning/dashboards/dashboards.yml,
infra/grafana/dashboards/agentgate.json (4 panels below). Keep memory small: add `mem_limit` or run only what you need.

## Step 4 - The dashboard (4 panels)
1 Requests per second: sum(rate(http_server_requests_seconds_count[1m])) by (application)
2 p99 latency: histogram_quantile(0.99, sum(rate(http_server_requests_seconds_bucket[1m])) by (le, application))
3 Budget left (gauge) for tenant acme: budget_available{tenant="acme"}
4 Circuit state: resilience4j_circuitbreaker_state (VERIFY exact metric/labels in your Prometheus targets page)
Screenshot the dashboard DURING the k6 run (Phase 10) for the README.

## Step 5 - One trace across services
Send one action through the Orchestrator; in Grafana -> Explore -> Tempo search by service orchestrator-service; you should see spans
for orchestrator -> policy and orchestrator -> budget. RestClient built from the injected RestClient.Builder is instrumented automatically
(VERIFY: requests must use the Boot-managed builder). Kafka propagation is optional (spring.kafka.template.observation-enabled / listener observation; VERIFY).

## Commands
```
docker compose up -d prometheus grafana tempo        # after editing docker-compose.yml
docker compose ps
# Prometheus targets: http://localhost:9090/targets (UP for all services)
# Grafana: http://localhost:3000 (admin/admin first time)  -> dashboards "AgentGate"
Call GET http://localhost:8082/actuator/prometheus | Select-String "http_server_requests_seconds_bucket" | Select-Object -First 3
```

## Common errors
| Error | Fix |
|-------|-----|
| Prometheus target DOWN | service not running on host, or host.docker.internal not reachable, or wrong path |
| No traces in Tempo | wrong OTLP endpoint/port (4318 http vs 4317 grpc), sampling 0, Tempo not started |
| p99 panel empty | percentiles-histogram property missing |
| Docker eats RAM | start only needed containers; give Docker 8 GB; stop Grafana stack when not demoing |
| Port conflicts | change the HOST side of the port mapping; check wedmatch ports first |

## Done when
[ ] /actuator/prometheus in each service  [ ] dashboard with 4 panels showing data  [ ] one trace spanning 3 services  [ ] virtual threads on
[ ] screenshots in docs/images/  [ ] STATE.md + commit "observability: metrics, tracing, Grafana dashboard"
## Interview answer
"I exposed Micrometer metrics to Prometheus and traces through OpenTelemetry to Tempo. In Grafana I can see requests per second, p99 latency,
budget left and the circuit breaker state, and I can follow one action across the services by its trace id."
## Prompts
"Mode: WRITE (infra only). Write infra/prometheus.yml, infra/tempo.yml and the Grafana provisioning files for services on the host at
8081-8083, avoiding ports 5432, 6379, 9000, 1025, 8025. Tell me how to verify each target is UP."


==================================================================
## FILE: PHASE-10-loadtest-ci.md
==================================================================

# PHASE 10 - LOAD TEST (k6) AND CI (25-29 Dec, 5 days)

Goal: a repeatable load test with 1,000 virtual agents on ONE tenant that ends with a checked result "overspend = 0" and a recorded p99;
and a GitHub Actions workflow that builds and runs all tests on every push (green badge). Mode: WRITE allowed for the k6 script draft and
the CI file ("AI writes, I read"); MENTOR for understanding the result and fixing what breaks.

## Learn first (45 min)
k6 basics: virtual users (VUs), scenarios, thresholds, checks, Counter metric, setup()/teardown(), handleSummary; what p95/p99 mean;
why the check must be on the DATA (budget numbers), not only on HTTP codes.

## The test (load-tests/budget-race.js)
1 setup(): create the policy (ALLOW agent "bot", tool "send_email") and the budget: tenant "acme", totalLimit 10000 (reset first: use a new tenant
  name per run, for example "acme-"+Date.now(), so old data does not interfere).
2 Scenario: 1,000 VUs for 60 s (start with 100 VUs for 20 s to warm up, then ramp). Each iteration: POST /actions {tenantId, agentId "bot", tool "send_email",
  estimatedCost 50}; use the NORMAL tool mode (actual cost = estimate) and failure rate 0 so the numbers are exact. (Run a second scenario later with the 10 %
  failure rate to show refunds.)
3 Count outcomes with Counter metrics: completed, no_budget, other_errors (parse the JSON body status).
4 Wait for Kafka to drain: sleep 10-15 s after the load (teardown) before reading the budget.
5 teardown(): GET /budgets/{tenant}; CHECK: used + reserved <= 10000 (no overspend); completed*50 == used + reserved (every successful action is
  accounted for); available >= 0. Print a PASS/FAIL line and fail the run (throw) if broken.
6 thresholds: http_req_duration p(99) < <your measured target>; checks rate > 0.99; no 5xx.
Expected: 10000 / 50 = 200 actions complete; the other ~thousands get NO_BUDGET quickly. That is correct. The point is that 200 x 50 = 10000 exactly and
the budget never goes below zero even with 1,000 parallel agents.

## Run commands
```
winget install k6            # or run in Docker:  docker run --rm -i grafana/k6 run - < load-tests/budget-race.js  (use host.docker.internal for the URL then)
k6 run -e BASE=http://localhost:8083 load-tests/budget-race.js
k6 run --vus 100 --duration 20s -e BASE=http://localhost:8083 load-tests/budget-race.js     # warm-up
```
If the Gateway exists: BASE=http://localhost:8080/api and send a token; for the first run test the Orchestrator directly.

## What usually breaks (and what to tune)
| Symptom | Likely cause | Fix |
|---------|--------------|-----|
| connection refused / EOF | too many connections, Tomcat limits | virtual threads on (spring.threads.virtual.enabled=true); server.tomcat.max-connections |
| Hikari "connection not available" | DB pool too small / slow transactions | raise maximum-pool-size to 30-50; keep transactions short (D17) |
| Redis timeouts | Lettuce shares one connection; blocked by slow commands | check Redis latency; keep Lua tiny; do not use KEYS |
| p99 huge | Policy call not cached / sync HTTP calls | check Policy cache hit; consider the policy client timeout; run fewer JVMs on the laptop |
| overspend detected | REAL BUG | stop; reproduce with the race test; check D3/D4/D5, conditional updates, Redis-after-commit |
| numbers differ by a few tokens | events still draining or EXPIRED holds | wait longer; check reservation statuses |
| laptop freezes | too many JVMs + Docker | close IntelliJ extras; start with fewer VUs; record the true max you reached |
Record honestly: machine specs, VUs, duration, requests/s, p95, p99, completed count, overspend 0. Never invent numbers.

## CI - .github/workflows/ci.yml [W]
Trigger on push and pull_request. Steps: actions/checkout; actions/setup-java (temurin 21, cache maven); `mvn -B verify` (runs unit and Testcontainers tests;
GitHub-hosted ubuntu runners have Docker). Upload surefire reports on failure (actions/upload-artifact). Skip k6 in CI.
Badge in README: `![CI](https://github.com/Bin4yi/AI_gateway_springboot/actions/workflows/ci.yml/badge.svg)` (VERIFY the exact workflow file name).
Likely CI problems: tests that depend on local ports (use Testcontainers only), timing flakiness in Awaitility (raise timeouts a bit), Maven offline cache.
Local check before pushing: `mvn -B verify`.

## Done when
[ ] k6 script committed  [ ] a recorded run with overspend 0 and p99 (screenshot / summary saved in docs/results/)  [ ] CI green with badge
[ ] README results section drafted  [ ] STATE.md + commits
## Interview answer
"I load tested with 1,000 virtual agents on one tenant with a budget of 10,000 and 50 tokens per action. Exactly 200 actions completed, the others were
refused, and used plus reserved equalled 10,000 with no overspend. p99 was X ms on my laptop."  (fill X from the real run)
## Prompts
"Mode: WRITE. Draft load-tests/budget-race.js following PHASE-10. Use setup(), Counters, teardown() checks (used+reserved <= limit and completed*50 == used+reserved).
Explain each part in simple English. Then Mode: MENTOR for interpreting my results."


==================================================================
## FILE: PHASE-11-ship-it.md
==================================================================

# PHASE 11 - SHIP IT (30 Dec - 3 Jan, 5 days)

Goal: a repo a recruiter understands in 60 seconds, and me ready to talk about it. Mode: WRITE allowed for README/docs structure and Mermaid;
MENTOR for the interview practice (Gemini asks, I answer, Gemini corrects).

## README checklist (top to bottom)
[ ] Title + one-sentence story + CI badge
[ ] Architecture diagram (Mermaid) - draft:
```mermaid
flowchart LR
  Agent --> Gateway --> Orchestrator
  Orchestrator -->|REST| Policy
  Orchestrator -->|REST reserve| Budget
  Budget --> Redis[(Redis: fast gate)]
  Budget --> PG1[(Postgres: truth)]
  Orchestrator --> PG2[(Postgres: actions + outbox)]
  Orchestrator -->|outbox poller| Kafka[[Kafka]]
  Kafka -->|ActionCompleted / ActionFailed| Budget
  Kafka --> Audit[Audit log]
  Auth -.->|JWKS public keys| Gateway
```
[ ] A short GIF: start an action, see the trace / dashboard (screen recorder: ScreenToGif or the Windows Snipping Tool video)
[ ] Load-test result: screenshot + "1,000 agents, 0 overspend, p99 = X ms" (real numbers only)
[ ] "Run it" in 3 lines: git clone, docker compose up -d, start the services (or scripts/run-all.ps1), run scripts/e2e.ps1
[ ] Table: system design concept -> which file to look at (Atomic update -> reserve.lua; Optimistic locking -> Budget @Version; Idempotency ->
    IdempotencyAspect; Saga -> ActionServiceImpl + ActionEventListener; Outbox -> OutboxPoller; Circuit breaker -> PolicyClient; Cache -> PolicyServiceImpl; DLT -> KafkaConfig)
[ ] Design decisions: links to docs/decisions/*.md
[ ] "What I would do next": Kubernetes, multi-region, shared policy cache invalidation (Redis/Kafka), real LLM, Loki logs, Debezium, per-tenant quotas
[ ] Honest limits: say what is simplified or cut (for example "Token exchange uses a simple custom endpoint")

## docs/decisions/ (3-5 short notes, each: Context, Decision, Alternatives, Consequences; max 1 page)
why-redis-and-postgres.md (fast gate vs truth, rebuild), why-saga-not-2pc.md (2PC locks many DBs and blocks if one is down),
why-kafka-and-outbox.md (at-least-once, no lost events), why-caffeine-for-policies.md (local cache, 60 s staleness trade-off),
why-conditional-updates.md (commit/refund/expiry cannot double-process).

## Repo hygiene
[ ] .gitignore covers target/, .idea/, .env, CLAUDE.md, agentgate-videos/, *.mp4  [ ] no secrets in history (git log -p | Select-String "sk-")
[ ] commit history shows daily work; messages are clear  [ ] LICENSE (MIT) optional  [ ] tag v1.0: `git tag v1.0 ; git push --tags`
[ ] repo description + topics on GitHub (java, spring-boot, kafka, redis, microservices, saga, outbox)  [ ] pin the repo on my profile
[ ] scripts/e2e.ps1 runs green from a clean clone (test it on a fresh folder: git clone + docker compose up -d)

## CV bullets (use real numbers only)
"AgentGate - secure gateway for AI agents | Java 21, Spring Boot, Kafka, Redis, PostgreSQL, Docker
- Built 5 microservices that verify an agent's identity (OAuth 2.0 token exchange), permissions and token budget before every tool call.
- Prevented budget overspend under concurrency with an atomic Redis Lua reserve and a Postgres ledger; a k6 test with 1,000 agents showed 0 overspend at p99 = X ms.
- Guaranteed reliable processing with the Saga pattern, Transactional Outbox, idempotency keys, circuit breakers and a dead letter topic."

## Interview practice (Gemini asks one question at a time; I answer aloud/in writing; Gemini corrects in simple English)
Core 4 (see CORE-CONTEXT H). Then: why Lua not a Java lock? what if Redis restarts? what if Kafka is down? what is idempotency, where is it used?
what is optimistic locking and where? SKIP LOCKED? why no 2PC? at-least-once vs exactly-once? how do you test concurrency? what is a circuit
breaker? what does DENY wins mean? what is token exchange and the act claim? what would you change for 100x traffic (partitions, sharding Redis by tenant,
read replicas)? what are the weak points of your design (honest answers)? Finance angle (for LSEG-like companies): why money uses integers/BigDecimal, what
exactly-once means in settlement, how you reconcile (rebuild Redis from the ledger), how audit trails help compliance.
Practice 4 core answers out loud, slowly. A short clear answer beats a long one.

## Last days checklist
31 Dec: README complete, GIF recorded. 1 Jan: fresh-clone test, fix docs. 2 Jan: interview practice, CV. 3 Jan: rest, final push, tag.

## Done when
[ ] a stranger can run it from the README  [ ] CI green  [ ] numbers in README are real  [ ] I can explain every file without looking
## Prompts
"Mode: MENTOR. Act as an interviewer for a backend engineer role at a finance technology company. Ask me ONE question at a time about
AgentGate. After each answer, tell me what was weak in simple English and give a better 2-sentence answer."
"Mode: WRITE. Draft the README skeleton from PHASE-11 with placeholders for real numbers. Do not invent results."


==================================================================
## FILE: PROMPTS.md
==================================================================

# PROMPTS.md - ready-to-copy messages for Gemini (do not paste this whole file; copy ONE prompt)

Always start a new chat with: 00-CORE-CONTEXT.md, then STATE.md, then ONE PHASE file. Then use these.

## 1. Start of a session
"Mode: MENTOR. Phase <n>. Today I want to do: <one line>. Tell me the next ONE step and the command to verify it. Do not write the solution."

## 2. Learn a concept (cheap and safe)
"Explain <concept> in simple English with a tiny example that is NOT from my project. Then ask me one question to check I understood."
Examples of <concept>: Lua scripts in Redis; why @Transactional is ignored in self-invocation; CountDownLatch; AOP @Around; Kafka consumer group;
transactional outbox; FOR UPDATE SKIP LOCKED; circuit breaker states; JWT act claim; histogram_quantile.

## 3. Review (no changes)
"Mode: MENTOR. Review these files: <paste 1-3 files>. Don't change code. List PROBLEMS first (most serious first), then what is good, then the
next step. Check: layer rules, typos in names, SQL vs Java types, missing @Test, transaction boundaries, anything in CORE section G."

## 4. Hint when stuck (after 30 minutes)
"Mode: MENTOR. I am stuck on: <one sentence>. What I tried: <1-2 lines>. Error (first 30 lines): <paste>. Give me ONE hint, not the full answer."

## 5. Debug an error
"This failed when I ran <command>. Output (first error and its 'Caused by'): <paste>. Explain in simple English what it means, list the 3 most likely
causes for THIS project (check ports 5433/6380, versions in CORE section C), and give one command to test each cause."

## 6. Check against the plan
"Here is my STATE.md and the PHASE file. Which 'Done when' items are not met yet? Tell me the smallest next step."

## 7. WRITE mode (boilerplate only)
"Mode: WRITE. Write <Flyway SQL / DTO record / docker-compose service / GitHub Actions workflow / k6 script / README section / Mermaid diagram> for
<what>. Follow CORE decisions and ports. After the code, explain each part in 3 short lines and tell me how to verify."

## 8. Verify an answer (use when something looks new or suspicious)
"You used <class/property/artifact>. Which official doc page documents it for Spring Boot 3.5.6? If you are not sure, say NOT SURE and tell me how to check
it. Also tell me if there is a simpler way that uses only things already in the project."

## 9. Make the answer shorter
"Shorter. One step only. No theory. Just the next action and the verification command."

## 10. End of day
"Here is what I did today: <list>. Update my STATE.md checklist (show only the changed lines). Write my 3-line daily note (what I built, what I learned,
one interview answer). Then tell me the first task for tomorrow."

## 11. Interview practice
"Mode: MENTOR. Act as an interviewer for a Java/Spring Boot backend role. Topic: <Saga / idempotency / Redis Lua / Kafka outbox / OAuth token exchange>.
Ask ONE question at a time. After my answer, tell me what was weak in simple English and give a better 2-sentence answer."

## 12. When Gemini forgets the rules (long chat)
"Reminder: Mode MENTOR, simple English, hints before answers, no code in budget-service/orchestrator-service/common idempotency/auth config unless I say PAIR or WRITE,
no Co-Authored-By, only versions from the core context. Repeat the next step in one line."

## 13. New chat resume
Paste CORE + STATE + PHASE, then: "Resume. My last finished item is <item>. My next item is <item>. Give me the next ONE step."

## 14. Safe-command check (before running anything that deletes or resets)
"I plan to run: <command>. Explain what it removes or changes, whether it can touch my other project (wedmatch) or my data, and a safer alternative."
