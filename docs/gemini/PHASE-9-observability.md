# PHASE 9 - OBSERVABILITY (22-24 Dec, 3 days) - CUT-ABLE (cut this phase first if behind)

Goal: one Grafana dashboard (requests per second, p99 latency, budget left, circuit breaker state) and a trace that follows one action across
services. Mode: WRITE is allowed for almost everything here (infra/ config, compose, dashboards are "AI writes, I read").
I must still be able to explain: what a metric, a trace and a log are, and what p99 means.

NOTE FOR GEMINI: Property names for tracing/OTLP changed across Spring Boot versions. VERIFY against the Spring Boot 3.5 reference
("Observability" and "Metrics" chapters). Do not mix Boot 2 properties.

## Learn first (45 min)
Metrics (numbers over time) vs traces (one request across services) vs logs (events). Micrometer (metrics facade), Prometheus (pulls /actuator/prometheus),
Grafana (dashboards), OpenTelemetry (tracing standard), Tempo (stores traces). Percentiles: p99 = 99 % of requests are faster than this.

## Step 1 - In every service (policy, budget, orchestrator, later gateway/auth)
Dependencies [W]: micrometer-registry-prometheus, micrometer-tracing-bridge-otel, opentelemetry-exporter-otlp (spring-boot-starter-actuator already present).
application.yml:
```
management.endpoints.web.exposure.include: health,info,prometheus
management.metrics.distribution.percentiles-histogram.http.server.requests: true
management.tracing.sampling.probability: 1.0            # demo only; lower in real life
management.otlp.tracing.endpoint: http://localhost:4318/v1/traces      # VERIFY property name for Boot 3.5
logging.pattern.correlation: "[${spring.application.name:},%X{traceId:-},%X{spanId:-}] "   # VERIFY
spring.threads.virtual.enabled: true                     # virtual threads (plan item)
```
Check: GET http://localhost:8082/actuator/prometheus shows http_server_requests_seconds_bucket.

## Step 2 - Custom metrics (budget-service; I write the Java, MENTOR)
A Micrometer Gauge for the demo tenant: budget_available{tenant="acme"} read from Redis (limit - used - reserved). Counters:
budget_reserve_total{result="ok|refused"}. Keep tenant cardinality low (do not tag by every tenant in production; say this in the README).
Circuit breaker metrics come from Resilience4j automatically (resilience4j_circuitbreaker_state) when the Micrometer integration is on (VERIFY).

## Step 3 - docker-compose additions [W] (append services; do not change existing ones)
prometheus (image prom/prometheus), grafana (grafana/grafana), tempo (grafana/tempo) with OTLP receivers on 4317/4318.
Services run on the HOST (IntelliJ), so Prometheus scrapes host.docker.internal:8081/8082/8083 (works on Docker Desktop).
Ports must not clash: Grafana host 3000, Prometheus 9090, Tempo 3200; avoid wedmatch ports (9000, 1025, 8025, 5432, 6379).
Files [W]: infra/prometheus.yml (scrape_configs with metrics_path /actuator/prometheus), infra/tempo.yml,
infra/grafana/provisioning/datasources/ds.yml (Prometheus + Tempo), infra/grafana/provisioning/dashboards/dashboards.yml,
infra/grafana/dashboards/agentgate.json (4 panels below). Keep memory small: add `mem_limit` or run only what you need.

## Step 4 - The dashboard (4 panels)
1 Requests per second: sum(rate(http_server_requests_seconds_count[1m])) by (application)
2 p99 latency: histogram_quantile(0.99, sum(rate(http_server_requests_seconds_bucket[1m])) by (le, application))
3 Budget left (gauge) for tenant acme: budget_available{tenant="acme"}
4 Circuit state: resilience4j_circuitbreaker_state (VERIFY exact metric/labels in your Prometheus targets page)
Screenshot the dashboard DURING the k6 run (Phase 10) for the README.

## Step 5 - One trace across services
Send one action through the Orchestrator; in Grafana -> Explore -> Tempo search by service orchestrator-service; you should see spans
for orchestrator -> policy and orchestrator -> budget. RestClient built from the injected RestClient.Builder is instrumented automatically
(VERIFY: requests must use the Boot-managed builder). Kafka propagation is optional (spring.kafka.template.observation-enabled / listener observation; VERIFY).

## Commands
```
docker compose up -d prometheus grafana tempo        # after editing docker-compose.yml
docker compose ps
# Prometheus targets: http://localhost:9090/targets (UP for all services)
# Grafana: http://localhost:3000 (admin/admin first time)  -> dashboards "AgentGate"
Call GET http://localhost:8082/actuator/prometheus | Select-String "http_server_requests_seconds_bucket" | Select-Object -First 3
```

## Common errors
| Error | Fix |
|-------|-----|
| Prometheus target DOWN | service not running on host, or host.docker.internal not reachable, or wrong path |
| No traces in Tempo | wrong OTLP endpoint/port (4318 http vs 4317 grpc), sampling 0, Tempo not started |
| p99 panel empty | percentiles-histogram property missing |
| Docker eats RAM | start only needed containers; give Docker 8 GB; stop Grafana stack when not demoing |
| Port conflicts | change the HOST side of the port mapping; check wedmatch ports first |

## Done when
[ ] /actuator/prometheus in each service  [ ] dashboard with 4 panels showing data  [ ] one trace spanning 3 services  [ ] virtual threads on
[ ] screenshots in docs/images/  [ ] STATE.md + commit "observability: metrics, tracing, Grafana dashboard"
## Interview answer
"I exposed Micrometer metrics to Prometheus and traces through OpenTelemetry to Tempo. In Grafana I can see requests per second, p99 latency,
budget left and the circuit breaker state, and I can follow one action across the services by its trace id."
## Prompts
"Mode: WRITE (infra only). Write infra/prometheus.yml, infra/tempo.yml and the Grafana provisioning files for services on the host at
8081-8083, avoiding ports 5432, 6379, 9000, 1025, 8025. Tell me how to verify each target is UP."
