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
