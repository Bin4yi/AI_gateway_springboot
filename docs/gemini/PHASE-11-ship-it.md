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
