# PHASE 8 - AUTH SERVICE AND GATEWAY (16-21 Dec, 6 days) - Tier 1 first, Tier 2 only if time is left

Goal: agents get a SMALL token (not the user's full token); every service accepts only valid tokens; the Policy check compares the
token's agent with the agentId in the request; the Gateway is the single front door with a rate limit. Mode: MENTOR for
auth-service/src/**/config/ (token exchange configuration is my hand-written file); [W] for POMs, SQL, routes/yml.
This is my real strength area (OAuth 2.0, token exchange RFC 8693 from my WSO2 work), so I want to understand every line.

NOTE FOR GEMINI: Spring Authorization Server APIs change a lot between versions. Always say which version you assume (Boot 3.5.6 manages
Spring Authorization Server 1.5.x - VERIFY in the docs) and say NOT SURE when you are. Use the official reference "Spring Authorization
Server" (spring.io) and the "OAuth 2.0 Token Exchange" section.

## The token model (decision D22)
Token for an agent (JWT): sub = user id; act = { "sub": "<agentId>" } (RFC 8693 actor claim); scope = a NARROWER list than the user's
(user: read write; agent: read); tenant_id = "<tenant>"; short expiry (5-15 min). Policy checks act.sub == agentId in the request, so one
agent cannot pretend to be another.

## Tier 1 (do first, about 3 days) - simple and safe
1 auth-service (port 9100, NOT 9000: wedmatch uses it): Spring Authorization Server + JDBC (auth_db). Flyway: users table + the standard
  authorization-server tables (oauth2_registered_client, oauth2_authorization, oauth2_authorization_consent; copy the SQL from the
  library's classpath schema files - VERIFY paths in the docs). [W] for the SQL.
2 Registered clients: one client per agent (client_credentials) AND a "user" login (authorization_code or password-like test flow is
  out of scope; use client_credentials for users too, or a simple /login that issues a user token - choose the simplest that works).
3 Token customizer (auth-service/src/**/config/, I write it): OAuth2TokenCustomizer<JwtEncodingContext> adds tenant_id and act.sub for agent clients.
4 GET /oauth2/jwks works (public keys).
5 Resource servers: add spring-boot-starter-oauth2-resource-server to policy, budget, orchestrator;
  spring.security.oauth2.resourceserver.jwt.jwk-set-uri: http://localhost:9100/oauth2/jwks (or issuer-uri; VERIFY).
  SecurityFilterChain per service (Spring Security 6 lambda DSL): authorizeHttpRequests: /actuator/health and /swagger-ui/** /v3/api-docs/**
  permitAll; everything else authenticated; scopes: GET needs SCOPE_read, POST needs SCOPE_write (decide and note it in D22).
6 Policy check: @AuthenticationPrincipal Jwt jwt; read act claim map (jwt.getClaimAsMap("act")); if act.sub != request.agentId -> 403 ProblemDetail.
  tenantId in the request must equal the token's tenant_id (D14 replaced): never trust the body.
7 Service to service: Orchestrator forwards the caller's Authorization header to Policy and Budget (token relay) - simplest. (Alternative later: its own client_credentials token.)
8 Tests: no token -> 401; token with wrong tenant -> 403; wrong act.sub -> 403; valid token -> 200. Use spring-security-test jwt() request post processor
  (MockMvc) in unit/slice tests; real end-to-end with a token from the Auth Service by hand.
Commands:
```
Call POST http://localhost:9100/oauth2/token  (client_credentials with HTTP Basic client id/secret; VERIFY the form fields)
curl.exe -s -u agent-bot:secret -d "grant_type=client_credentials&scope=read" http://localhost:9100/oauth2/token
# decode the JWT payload at jwt.io (only for local dev tokens) or with PowerShell base64 on the middle part
Call GET http://localhost:9100/oauth2/jwks
```

## Tier 1b - Gateway (about 2 days)
gateway-service (port 8080; Spring Cloud Gateway on WebFlux; POM has spring-cloud-starter-gateway-server-webflux, oauth2-resource-server, data-redis-reactive).
Routes in application.yml: /api/actions/** -> http://localhost:8083 (StripPrefix=1), /api/policies/** -> 8081, /api/budgets/** -> 8082
(VERIFY predicate/filter property format for Spring Cloud 2025.0 in the docs). JWT validation at the edge (reactive resource server config,
SecurityWebFilterChain). Rate limit: RequestRateLimiter filter with RedisRateLimiter (replenishRate 20, burstCapacity 40) and a KeyResolver bean
returning the agent id (jwt act.sub) from ReactiveSecurityContextHolder; Redis host localhost port 6380. Test: send 100 quick requests ->
HTTP 429 appears; Redis key names are request_rate_limiter.{key}.tokens (VERIFY).
Gateway is reactive (WebFlux): do NOT mix Spring MVC code there.

## Tier 2 (only if time is left; cut first) - real token exchange
Spring Authorization Server supports the OAuth 2.0 Token Exchange grant (RFC 8693) in recent versions (VERIFY the version that added it and
the config class names). Flow: user token (subject_token) + agent identity (actor_token or client authentication) -> new token with a narrower
scope and act.sub. Request fields: grant_type=urn:ietf:params:oauth:grant-type:token-exchange, subject_token, subject_token_type=urn:ietf:params:oauth:token-type:access_token,
scope. Time-box: 4 days total. If it does not work: FALLBACK = a small custom endpoint POST /token/exchange in auth-service that validates the incoming JWT
and issues a narrower JWT with act.sub; write it in the README as a documented decision.

## Common errors
| Error | Fix |
|-------|-----|
| 401 on every call | wrong jwk-set-uri/issuer, Auth Service not running, clock skew, token expired |
| 403 | missing scope authority (SCOPE_read) or act.sub mismatch |
| Gateway 429 immediately | key resolver returns empty key or the same key for all; replenishRate too low |
| Auth port conflict | 9000 is wedmatch; use 9100 |
| javax / WebSecurityConfigurerAdapter in answers | wrong version; ask for the Spring Security 6 lambda DSL |
| Jwt claim "act" is a map | use getClaimAsMap, not getClaimAsString |

## Done when
[ ] Tier 1: 401 without token, 403 for wrong agent/tenant, 200 for valid  [ ] Gateway routes + JWT + rate limit (429 demo)
[ ] (optional) token exchange or documented fallback  [ ] D14 replaced by the token's tenant_id  [ ] STATE.md + commits
## Interview answer
"An agent never gets the user's full token. It gets a smaller token: sub is the user, act.sub is the agent, the scope is narrower. Services check
the signature with the Auth Service's public keys (JWKS) and Policy checks that the agent in the token is the agent in the request."
## Prompts
"Mode: MENTOR. Explain RFC 8693 token exchange with a tiny example, then give a hint for my token customizer. I write the config class. Say which
Spring Authorization Server version you assume."
