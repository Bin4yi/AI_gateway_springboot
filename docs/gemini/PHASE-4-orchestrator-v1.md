# PHASE 4 - ORCHESTRATOR v1 (28-30 Nov, 3 days)

Goal: POST /actions on port 8083 runs one agent action from start to end (synchronously): save STARTED, ask Policy, reserve in Budget,
run a fake tool, store the final status. GET /actions/{id} shows it. Mode: MENTOR (orchestrator-service is hints-only; Flyway V1,
POM plugin and DTO records are [W] allowed).

## Learn first (45 min)
RestClient (Spring 6.1+): post()/get(), uri(), body(), retrieve(), body(Class); 4xx -> HttpClientErrorException (Conflict is a subclass);
why NOT to keep a DB transaction open during HTTP calls; Strategy pattern (tool modes); State pattern (action status).

## Already prepared
POM has spring-boot-maven-plugin; Flyway V1__create_orchestrator_tables.sql (actions, outbox) exists. You write the rest.

## application.yml (nested YAML)
server.port 8083; spring.application.name orchestrator-service; spring.datasource.url jdbc:postgresql://localhost:5433/orchestrator_db,
user/password agentgate; spring.jpa.hibernate.ddl-auto validate; custom keys agentgate.policy.base-url http://localhost:8081 and
agentgate.budget.base-url http://localhost:8082. (The pom contains spring-kafka: a Kafka warning in the log is fine until Phase 5.)

## Files (package com.agentgate.orchestrator; orchestrator-service/src/main/java/com/agentgate/orchestrator/)
| File | Content |
|------|---------|
| OrchestratorServiceApplication.java | @SpringBootApplication + main |
| entity/ActionStatus.java | enum STARTED, COMPLETED, FAILED, DENIED, NO_BUDGET |
| entity/Action.java | maps actions: UUID id, tenantId, agentId, tool, Map<String,Object> input (@JdbcTypeCode(SqlTypes.JSON)), status, UUID reservationId, long estimatedCost, Long actualCost, String failureReason, Instant createdAt, updatedAt. ctor creates id, STARTED, timestamps. State methods (no setters): markDenied(), markNoBudget(), markReserved(UUID), markCompleted(long), markFailed(String); each updates updatedAt |
| repository/ActionRepository.java | JpaRepository<Action, UUID> |
| dto/CreateActionRequest.java [W] | record(@NotBlank tenantId, agentId, tool; @Positive long estimatedCost; Map<String,Object> input nullable) |
| dto/ActionResponse.java [W] | record(UUID id, tenantId, agentId, tool, String status, Long actualCost, String failureReason, Instant createdAt) |
| client/dto/CheckRequest, CheckResponse, ReserveRequest, ReserveResponse [W] | COPIES of the Policy / Budget records (decision D11) |
| client/PolicyClient.java | @Component; RestClient with policy base URL; boolean isAllowed(tenant, agent, tool) -> POST /policies/check |
| client/BudgetClient.java | @Component; Optional<ReserveResponse> reserve(tenantId, actionId, amount): POST /budgets/{tenant}/reserve with header Idempotency-Key = actionId; catch HttpClientErrorException.Conflict -> Optional.empty() |
| config/RestClientConfig.java | two RestClient beans from the injected RestClient.Builder with the two base URLs |
| tool/ToolRunner.java, ToolResult.java, ToolFailedException.java | interface ToolResult run(Action); record ToolResult(long realCost) |
| tool/FakeToolRunner.java | input.simulate: none -> sleep 200 ms, cost = estimate; VARIABLE_COST -> cost 50-100 % of estimate; SLOW_3S -> sleep 3000 ms; HTTP_500 -> throw ToolFailedException |
| service/ActionStateService.java (+Impl) | small @Service, @Transactional methods: create(request), markDenied(id), markNoBudget(id), markReserved(id, reservationId), markCompleted(id, cost), markFailed(id, reason), get(id) |
| service/ActionService.java + ActionServiceImpl.java | facade (flow below); NOT one big @Transactional |
| controller/ActionController.java | POST /actions 201 -> ActionResponse; GET /actions/{id} 200 |
| exception/ActionNotFoundException, GlobalExceptionHandler | 404 and validation 400 as ProblemDetail |

WARNING: ActionStateService is a SEPARATE bean on purpose. If you call @Transactional methods with this.method() in the same class,
the annotation is ignored (self-invocation trap), and a big @Transactional on start() would hold a DB connection during HTTP calls.

## Flow in ActionServiceImpl.start
```
1 stateService.create(request)                          // STARTED
2 allowed = policyClient.isAllowed(...)  -> false: markDenied, return
3 reservation = budgetClient.reserve(tenant, id.toString(), estimate) -> empty: markNoBudget, return
  stateService.markReserved(id, reservation.reservationId())
4 try { result = toolRunner.run(action); actual = min(result.realCost(), estimate) (D15; log if more); markCompleted(id, actual) }
  catch (ToolFailedException e) { markFailed(id, e.getMessage()) }
5 return ActionResponse (reload)
```
In v1 the reservation stays HELD after COMPLETED / FAILED: committing or refunding needs Kafka (Phase 5).

## Unit tests (ActionServiceImplTest; Mockito mocks PolicyClient, BudgetClient, ToolRunner, ActionStateService)
1 start_policyDenies_marksDenied: budget client never called; markDenied called.
2 start_noBudget_marksNoBudget: reserve returns empty; tool runner never called.
3 start_toolFails_marksFailed. 4 start_happyPath_completes: cost 32, estimate 50 -> markCompleted(id, 32).
5 start_costAboveEstimate_capped: tool cost 80, estimate 50 -> markCompleted(id, 50).

## End-to-end manual test (Policy 8081, Budget 8082, Orchestrator 8083 running; containers up)
```
Call POST http://localhost:8081/policies @{tenantId="e2e";agentId="bot";tool="send_email";effect="ALLOW"}
Call POST http://localhost:8082/budgets  @{tenantId="e2e";totalLimit=300}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50;input=@{simulate="VARIABLE_COST"}}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="send_email";estimatedCost=50;input=@{simulate="HTTP_500"}}
Call POST http://localhost:8083/actions  @{tenantId="e2e";agentId="bot";tool="delete_data";estimatedCost=10}
```
Expected statuses: COMPLETED (actual 50), COMPLETED (actual 25-50), FAILED (reason set), DENIED (no reservation row for it).
Check: `docker exec agentgate-postgres psql -U agentgate -d orchestrator_db -c "select tool,status,estimated_cost,actual_cost,failure_reason from actions order by created_at"`.

## Common errors
| Error | Fix |
|-------|-----|
| Connection refused 8081/8082 | start Policy / Budget |
| Budget answers 400 missing Idempotency-Key | BudgetClient must send the header (action id) |
| HttpClientErrorException$Conflict escapes | catch it in BudgetClient, return Optional.empty() |
| wrong column type [input] | missing @JdbcTypeCode(SqlTypes.JSON) on the map |
| Status stays STARTED | @Transactional ignored (self-invocation) or exception swallowed |

## Done when
[ ] 5 tests green  [ ] 4 scenarios as expected  [ ] GET unknown id -> 404  [ ] commit in 2-3 small commits
## Interview answer
"The Orchestrator is the facade for one action: it saves STARTED, asks Policy, reserves budget, runs the tool and stores the final
status. I never hold a database transaction while waiting for HTTP; every state change is its own short transaction."
## Prompts
"Mode: MENTOR. Review ActionServiceImpl, ActionStateService, BudgetClient and ActionServiceImplTest. Don't change code. Is a
transaction open during an HTTP call? Is there a self-invocation trap? Is the 409 handled? Layer rules?"
