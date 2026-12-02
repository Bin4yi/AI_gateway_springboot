# AGENTGATE - FULL PROJECT CONTEXT (paste this into a new AI chat first)

Written 19 Nov 2026. Everything below is true for the repository at that date.

## 0. HOW YOU (THE AI) MUST WORK WITH ME

- I am Binula, a beginner in Spring Boot. English is my second language: use SIMPLE English, short sentences.
- I am learning. The goal is that I can explain EVERY line in a job interview. Do not dump finished services.
- RULES (from my CLAUDE.md):
  - In these folders do NOT write code. Give hints, explain, and review only:
    budget-service/, orchestrator-service/, common/src/**/idempotency/, auth-service/src/**/config/
  - You MAY write: docker-compose, pom.xml, Flyway SQL, DTO records, mappers, infra/ config, CI, README, k6 scripts.
  - When I say "review": list problems first, do not fix unless I say "fix it".
  - When I am stuck: give a HINT first, not the full answer.
  - Layer rules: Controller -> Service -> Repository/DAO. DTOs are Java records. Entities never leave the
    service layer. Constructor injection only (no @Autowired on fields). @Transactional only on service methods.
  - Do not add new tools or ideas that are not in the plan. Put them in "What I would do next".
- Git: I commit with my own name only. NEVER add a "Co-Authored-By" line for any AI.
- Teaching style that works for me: explain the idea with a tiny example (not my code), use tables, then let me write it.
- When you review my code, compare it with the SQL file (column names and types), and check for typos
  (I made typos like tenent / tennat before), missing @Test annotations, and missing annotations on classes.
- Windows 11, PowerShell 7, Docker Desktop, IntelliJ IDEA, Java 21 (Temurin), Maven 3.9.16.

## 1. THE PROJECT IN ONE PARAGRAPH

AgentGate is a gateway that sits between AI agents and company tools. Every agent action must pass 3 checks:
(1) who is the agent, (2) is it allowed (policy), (3) does the company still have budget.
The one hard problem: many agents of one company spend the SAME budget at the same moment. Without care, two
agents both see "100 tokens left" and both spend 100 (200 spent). The project makes that impossible and proves it
with a test: 200 threads reserve 1 token each on a budget of 100 -> exactly 100 succeed. Final goal: a load test
with 1,000 agents, overspend = 0.
Purpose: a portfolio project for Java / Spring Boot backend jobs (career fair in early January 2027).
I am also interested in finance / capital-markets companies (for example LSEG). Story for recruiters:
"I built a secure gateway for AI agents in Spring Boot. 1,000 agents can spend the same budget at the same time,
and it never overspends."

## 2. ARCHITECTURE

Five Spring Boot services + shared module, one Maven multi-module monorepo, one Postgres server with ONE
SEPARATE DATABASE PER SERVICE (no service reads another service's database).

| Service        | Port | Job |
|----------------|------|-----|
| gateway-service| 8080 | Front door: JWT check, rate limit (Redis), routes /api/**. NOT STARTED (cut for now). |
| auth-service   | 9100 (planned) | Spring Authorization Server, token exchange RFC 8693, JWKS. NOT STARTED (cut for now). |
| policy-service | 8081 | allow/deny for one action. DONE. |
| budget-service | 8082 | tenant token budget, Redis Lua reserve + Postgres ledger. IN PROGRESS (the star). |
| orchestrator-service | 8083 | runs one action end to end (Saga), fake tool, outbox, audit. PREPARED ONLY. |
| common         | -    | shared: event classes, @Idempotent annotation + aspect. |

Communication: REST when an answer is needed now (Orchestrator -> Policy, Orchestrator -> Budget reserve).
Kafka when telling others something happened (ActionCompleted/ActionFailed -> Budget commit/refund; audit).
Kafka message key = tenantId (keeps order per tenant). Event JSON: eventId (UUID), eventType, occurredAt, payload.
Topics: action-events (ActionStarted, ActionCompleted, ActionFailed), budget-events (BudgetCommitted, BudgetRefunded),
action-events.DLT (dead letter after 3 failures).

Happy path of one action:
1. POST /actions (Idempotency-Key). 2. Gateway checks token + rate limit. 3. Orchestrator saves action STARTED.
4. Asks Policy: allowed? no -> DENIED. 5. Asks Budget to reserve N tokens: Redis Lua script
(if limit-used-reserved >= N then reserved += N). Not enough -> NO_BUDGET. 6. Runs the (fake) tool.
7. ONE DB transaction: status COMPLETED + insert event into outbox table. 8. Outbox poller sends to Kafka.
9. Budget reads event: reserved -= estimate, used += real cost; saves eventId in processed_events (skip duplicates).
If the tool fails: status FAILED, ActionFailed event, Budget refunds. If nobody finishes: cleanup job frees the
hold after 5 minutes. Money is always committed, refunded, or freed.

"Redis is the fast gate. Postgres is the truth":
Lua reserve in Redis first (losers rejected at once). Each winner writes a HELD row in Postgres BEFORE the API
returns 201. If that write fails, undo the Redis reserve. If Redis restarts, rebuild it from Postgres
(reserved = sum of HELD estimated, used = sum of COMMITTED actual). Redis AOF appendfsync everysec is on.

Not used on purpose: 2PC (locks many DBs, stuck if one is down; Saga is used instead), RabbitMQ, gRPC, GraphQL,
Debezium, Eureka, Kubernetes (maybe at the end), a real LLM (fake tool), a frontend (Swagger UI + Grafana).

## 3. TECH STACK AND VERSIONS

Java 21; Spring Boot 3.5.6; Spring Cloud 2025.0.0; Maven multi-module (parent pom: com.agentgate:agentgate-parent
0.1.0-SNAPSHOT); PostgreSQL 16 + Flyway; Redis 7; Kafka (KRaft, apache/kafka:3.9.1, one broker); Spring Data JPA
(Hibernate), Spring Data Redis, Spring Kafka, Resilience4j (spring-cloud-starter-circuitbreaker-resilience4j),
springdoc-openapi 2.8.9, MapStruct 1.6.3 (not used yet), Caffeine (Policy cache), JUnit 5, Mockito, AssertJ,
Testcontainers, Awaitility, k6 (planned), Docker Compose, GitHub Actions (planned).
JSON columns use Postgres JSONB + @JdbcTypeCode(SqlTypes.JSON).

## 4. LOCAL ENVIRONMENT (IMPORTANT, EASY TO GET WRONG)

Repo root: C:\Users\User\Desktop\spring_boot  (GitHub: Bin4yi/AI_gateway_springboot, branch main).
docker-compose.yml starts 3 containers: agentgate-postgres, agentgate-redis, agentgate-kafka.

| What | Host port | Note |
|------|-----------|------|
| Postgres | 5433 -> 5432 | ANOTHER project of mine (wedmatch) uses 5432 |
| Redis | 6380 -> 6379 | wedmatch uses 6379 |
| Kafka | 9092 | |
| (wedmatch also uses 9000, 1025, 8025) | | never touch wedmatch containers |

Databases: auth_db, policy_db, budget_db, orchestrator_db (user agentgate / password agentgate).
Docker Engine is version 29: Testcontainers may fail with "client version 1.xx is too old, minimum 1.44".
Fixes: file src/test/resources/docker-java.properties with api.version=1.44, or set testcontainers.version
property in the parent pom to 1.21.4 or newer.
Terminal builds with "mvn -pl <module>" use the INSTALLED jar of common and parent: after changing common run
"mvn -q install -pl common -DskipTests" (parent pom once: "mvn -q install -N"). Run each service only once
(IntelliJ OR terminal), else "Port already in use".
PowerShell tip: Invoke-WebRequest returns application/problem+json bodies as byte[]: decode with UTF8.
In docker exec, wrap commands that contain a comma in: sh -c "redis-cli --eval /reserve.lua key , 50".
Do not print or commit the .env file (it holds an OpenAI key, ignored by git). CLAUDE.md is untracked on purpose.

## 5. DATABASE SCHEMAS (Flyway V1 files exist)

policy_db.policies: id BIGSERIAL PK, tenant_id, agent_id, tool (VARCHAR), effect VARCHAR CHECK in (ALLOW,DENY),
  conditions JSONB default {}, created_at TIMESTAMPTZ. Index (tenant_id, agent_id, tool).

budget_db:
- budgets: tenant_id VARCHAR PK, total_limit BIGINT, used BIGINT, reserved BIGINT, version BIGINT (optimistic lock),
  CHECK (used + reserved <= total_limit), other CHECKs >= 0.
- reservations: id UUID PK, tenant_id FK budgets, action_id VARCHAR (UNIQUE index uq_reservations_action),
  estimated_amount BIGINT > 0, actual_cost BIGINT NULL, status in (HELD,COMMITTED,REFUNDED,EXPIRED),
  expires_at, created_at TIMESTAMPTZ. Indexes (status, expires_at) and (tenant_id, status).
- processed_events: event_id UUID PK, processed_at.
- idempotency_keys: key VARCHAR PK, response_json JSONB, created_at.

orchestrator_db (V1 written, no Java yet):
- actions: id UUID PK, tenant_id, agent_id, tool, input JSONB, status in (STARTED,COMPLETED,FAILED,DENIED,NO_BUDGET),
  reservation_id UUID NULL, estimated_cost BIGINT > 0, actual_cost BIGINT NULL, failure_reason, created_at, updated_at.
- outbox: id UUID PK, aggregate_id UUID, tenant_id, event_type, payload JSONB, created_at, sent_at NULL
  (NULL = not sent). Partial index on unsent rows.
- audit_log (hash chain per tenant) is planned for later.

auth_db: users (id, username, password_hash, tenant_id) + Spring Authorization Server tables (planned).

Redis keys: budget:{tenantId} = hash {limit, used, reserved} (integers as text);
idem:{key} = "IN_PROGRESS" (30 s) then saved JSON response (24 h); rate:{agentId} (gateway, planned).

## 6. WHAT IS DONE (STATE ON 19 NOV 2026)

All of this is committed and pushed except the files noted at the end of this section.

### Policy Service (port 8081) - DONE
Package com.agentgate.policy: PolicyServiceApplication; entity/Policy (fields id, tenantId, agentId, tool, effect(Effect enum),
conditions Map<String,Object> JSONB, createdAt; protected no-arg ctor; public ctor sets createdAt and turns null
conditions into Map.of()); entity/Effect {ALLOW, DENY}; repository/PolicyRepository (JpaRepository<Policy,Long> with
findByTenantIdAndAgentIdAndTool); dto records CreatePolicyRequest, PolicyResponse, CheckRequest, CheckResponse(allowed, reason);
service/PolicyService + PolicyServiceImpl; controller/PolicyController; exception/GlobalExceptionHandler;
config/CacheConfig (@EnableCaching).
Endpoints: POST /policies (201), GET /policies, POST /policies/check -> {allowed, reason}.
Business rule for check: any DENY -> not allowed ("denied by policy"); else any ALLOW -> allowed ("allowed by policy");
else not allowed ("no matching rule"). DENY always wins, default deny (zero trust), result does not depend on row order.
Caching: @Cacheable("policyChecks") on check (key = the CheckRequest record), @CacheEvict(value="policyChecks",
allEntries=true) on create. Caffeine spec maximumSize=1000,expireAfterWrite=60s. Verified: repeated checks add no
SELECT; creating a rule clears the cache. Limit: each running instance has its own cache (stale up to 60 s).
@Transactional on service methods; readOnly=true on list and check.
Validation errors -> GlobalExceptionHandler returns ProblemDetail (RFC 9457) 400 with an "errors" map (LinkedHashMap).
Tests: PolicyServiceImplTest with Mockito, 5 tests (no rules, only ALLOW, only DENY, ALLOW+DENY, DENY+ALLOW), all pass.

### Budget Service (port 8082) - IN PROGRESS
Committed: BudgetServiceApplication (@SpringBootApplication), application.yml (port 8082, datasource localhost:5433/budget_db,
ddl-auto validate, redis localhost:6380), Flyway V1, reserve.lua, entities, repositories, DTOs.
- entity/Budget: @Id String tenantId, long totalLimit, used, reserved, @Version long version; protected no-arg ctor;
  public Budget(String tenantId, long totalLimit) (used = reserved = 0); getters only.
- entity/Reservation: @Id UUID id, String tenantId, String actionId, long estimatedAmount, Long actualCost (nullable),
  @Enumerated(STRING) ReservationStatus status, Instant expiresAt, Instant createdAt; ctor
  Reservation(tenantId, actionId, estimatedAmount) sets random UUID, HELD, actualCost null, createdAt now, expiresAt now+5 min.
- entity/ReservationStatus {HELD, COMMITTED, REFUNDED, EXPIRED}.
- repository/BudgetRepository (JpaRepository<Budget,String>), ReservationRepository (JpaRepository<Reservation,UUID>).
- dto records: ReserveRequest(@NotBlank String actionId, @Positive long amount), ReserveResponse(UUID reservationId,
  String tenantId, String actionId, long amount, String status, Instant expiresAt),
  BudgetResponse(String tenantId, long totalLimit, long used, long reserved, long available).
- scripts/reserve.lua (tested in real Redis: 200 parallel reserves of 1 on budget 100 -> exactly 100 succeeded):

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
(KEYS[1] = "budget:{tenantId}", ARGV[1] = amount; returns 1 reserved, 0 refused or no budget.)

NOT written yet in budget-service: RedisConfig (RedisScript bean), dao/BudgetRedisDao, service layer, controller,
exceptions/handler, rebuild, tests, idempotency. These are Days 1-4 of the plan below.

### Orchestrator - PREPARED ONLY
pom has spring-boot-maven-plugin and Flyway V1 (actions, outbox). No Java code yet.

### Common - PREPARED
pom has optional dependencies: spring-boot-starter-aop, data-redis, web (for the @Idempotent aspect). No Java yet.

### Not done at all
auth-service, gateway-service, Kafka code (outbox poller, listeners, DLT), cleanup job, Saga test, k6 load test,
CI (GitHub Actions), observability (Grafana/Prometheus/Tempo/Loki), README.

Uncommitted on 19 Nov: common/pom.xml (web dependency), orchestrator-service/pom.xml (plugin),
orchestrator V1 SQL, docs/notes/*.

## 7. DECISIONS ALREADY MADE (do not reopen without a reason)

D1 Money = whole tokens (long). D2 Redis = fast gate, Postgres = truth. D3 reserve writes ONLY a reservations row (HELD);
it does not update budgets.reserved in Postgres (would serialise a tenant's requests); budgets.used changes on commit;
Redis reserved can be rebuilt as sum of HELD. D4 Redis reserve first, then the Postgres row (compensate on failure).
D5 BudgetServiceImpl.reserve has NO @Transactional (a transaction commits after the method body, so a commit error
would escape the try/catch that undoes Redis; without it save() commits inside the try).
D6 Missing budget and not-enough budget both -> HTTP 409. D7 Codes: 201 reserve ok, 409 no budget / duplicate in
progress, 400 validation or missing key, 404 unknown id; errors are ProblemDetail.
D8 Unique index on reservations.action_id (one reservation per action). D9 Hold time 5 minutes.
D10 Idempotency key in Redis idem:{key}, SET NX 30 s while running, 24 h after completion; duplicate while running -> 409;
method throws -> delete key. D11 Small DTO records are copied into the Orchestrator (not shared via common).
D12 No MapStruct yet (private toResponse). D13 Orchestrator v1 is synchronous (POST /actions returns final status);
Kafka commit/refund come later. D14 tenantId comes from the request body for now (Auth/Gateway cut).
D15 If actual cost > estimate, charge only the estimate and log it. D16 Tests are named *Test, use Testcontainers with
@ServiceConnection (Postgres via PostgreSQLContainer, Redis via GenericContainer "redis:7-alpine" with name="redis").
D17 Auth and Gateway are cut from the next 6 days.
Other facts: Orchestrator state changes are short @Transactional methods in a SEPARATE bean (ActionStateService)
to avoid holding a DB transaction during HTTP calls and to avoid the self-invocation trap.
Fake tool modes in input.simulate: none (200 ms), VARIABLE_COST, SLOW_3S, HTTP_500.

## 8. THE NEXT 6 DAYS (19-24 Nov 2026) - SUMMARY OF THE PLAN

Day 1: budget-service create/reserve/get: RedisConfig (DefaultRedisScript<Long> from classpath scripts/reserve.lua),
  BudgetRedisDao (StringRedisTemplate.execute(script, List.of(key), String.valueOf(amount)); release = HINCRBY -amount;
  init = HSET; read = HGETALL), exceptions + GlobalExceptionHandler (409/404), BudgetService + Impl, BudgetController:
  POST /budgets (201), GET /budgets/{tenantId}, POST /budgets/{tenantId}/reserve (201).
Day 2: real reserve flow (Redis reserve; try save HELD Reservation; catch RuntimeException -> dao.release -> rethrow),
  JPQL sumEstimated/sumActual, BudgetRebuildService + ApplicationRunner, 5 Mockito tests (incl. DB failure -> release called).
Day 3: Testcontainers AbstractIntegrationTest + ReservationRaceTest: 200 threads, CountDownLatch start gate, budget 100,
  amount 1 -> exactly 100 succeed, Redis reserved == 100, Postgres HELD rows == 100; undo test with duplicate actionId.
Day 4: @Idempotent annotation + IdempotencyAspect in common (header Idempotency-Key via RequestContextHolder, SET NX,
  IN_PROGRESS, saved JSON, delete key on exception); scanBasePackages must include com.agentgate.common; 5 tests (MockMvc).
Day 5: Orchestrator v1: Action entity with state methods, PolicyClient/BudgetClient (RestClient; Budget 409 -> empty Optional;
  send Idempotency-Key = actionId), ToolRunner strategy + FakeToolRunner, ActionServiceImpl facade (STARTED -> DENIED /
  NO_BUDGET / COMPLETED / FAILED), POST /actions and GET /actions/{id}, 5 Mockito tests, manual end-to-end test.
Day 6: outbox rows written in the same transaction as the final status (no poller yet), scripts/e2e.ps1, clean-up, README draft.
After that (not started): Kafka week (outbox poller with FOR UPDATE SKIP LOCKED, Budget listener commit/refund,
processed_events, DLT), cleanup job, Saga test with Awaitility, k6 load test (1,000 agents, overspend = 0, p99),
GitHub Actions CI, simple JWT or full token exchange, polish.
Cut order if time is short: Loki, policy cache, gateway rate limit. NEVER cut the race test or the Saga.
A detailed file-by-file version of this plan is in docs/notes/six-day-plan.pdf.

## 9. LESSONS FROM MY MISTAKES (watch for these when reviewing my code)

- Typos in field names (tenentId, tennatId) break Hibernate schema validation (column names are camelCase -> snake_case).
- Java field types must match SQL types: VARCHAR -> String, BIGINT NOT NULL -> long, nullable BIGINT -> Long, UUID -> UUID.
- A test method without @Test is silently skipped: always check "Tests run: N".
- A class without @SpringBootApplication starts but gives "no ServletWebServerFactory".
- Repository must be an interface; a class cannot "extends" JpaRepository.
- Spring Boot 3 YAML key is spring.data.redis.* (not spring.redis.*).
- Do not use field injection; one constructor needs no @Autowired.
- Default deny and DENY-wins must not depend on loop order.
- application.yml must be real nested YAML (flat dotted keys belong in .properties).

## 10. INTERVIEW ANSWERS I AM PRACTISING

1. Project: "A gateway for AI agents. It checks who the agent is, if it is allowed, and if there is budget. The hard part was stopping overspend when 1,000 agents spend at once."
2. Overspend: "A Redis Lua script checks and reserves in one step. Nobody can jump in between. Proved with a test: 200 threads, budget 100, exactly 100 succeed."
3. Tool fails after reserve: "Saga. The Orchestrator sends ActionFailed, Budget refunds. If nobody finishes, a cleanup job frees it after 5 minutes."
4. Kafka down while saving: "Outbox: I save the action and the event in one DB transaction. A poller sends it later."

## 11. STARTER PROMPT TO USE AFTER PASTING THIS FILE

"Read the context above. Act as my Spring Boot mentor following section 0. Today I am on Day <N> of the plan in section 8.
I wrote <files>. Review them (do not change code). List problems first, in simple English. Then give hints for the next step."
