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
