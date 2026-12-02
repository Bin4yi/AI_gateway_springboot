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
