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
