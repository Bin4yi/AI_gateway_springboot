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
