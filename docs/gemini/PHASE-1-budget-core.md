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
