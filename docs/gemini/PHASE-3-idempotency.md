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
