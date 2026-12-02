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
