package com.agentgate.gateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewaySecurityAndRateLimitTest {

    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static final RSAKey RSA_KEY;
    static final HttpServer MOCK_SERVER;

    static {
        REDIS.start();
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair kp = gen.generateKeyPair();
            RSA_KEY = new RSAKey.Builder((RSAPublicKey) kp.getPublic())
                    .privateKey((RSAPrivateKey) kp.getPrivate())
                    .keyID("test-kid")
                    .build();

            String jwksJson = new JWKSet(RSA_KEY).toString();

            MOCK_SERVER = HttpServer.create(new InetSocketAddress(0), 0);
            MOCK_SERVER.createContext("/.well-known/jwks.json", ex -> respond(ex, 200, jwksJson));
            MOCK_SERVER.createContext("/actions/test", ex -> {
                String tenant = ex.getRequestHeaders().getFirst("X-Tenant-Id");
                String user = ex.getRequestHeaders().getFirst("X-User-Id");
                String agent = ex.getRequestHeaders().getFirst("X-Agent-Id");
                String body = "{\"tenant\":\"" + tenant + "\",\"user\":\"" + user + "\",\"agent\":\"" + agent + "\"}";
                respond(ex, 200, body);
            });
            MOCK_SERVER.start();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to start test fixtures", e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String mockBase = "http://localhost:" + MOCK_SERVER.getAddress().getPort();
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> mockBase + "/.well-known/jwks.json");
        // Point orchestrator-service route (index 3) to mock server with tiny burst limit for fast 429 test
        registry.add("agentgate.orchestrator.url", () -> mockBase);
        registry.add("agentgate.ratelimit.replenish", () -> "1");
        registry.add("agentgate.ratelimit.burst", () -> "2");
    }

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void missingToken_returns401() {
        webTestClient.get().uri("/actions/test")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void wrongScope_returns403() throws Exception {
        String token = signJwt("alice", "tenant-scope", "policies:read", "report-bot");

        webTestClient.get().uri("/actions/test")
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void validDelegationJwt_routesAndReplacesSpoofedHeaders() throws Exception {
        String tenant = "tenant-ok-" + UUID.randomUUID();
        String token = signJwt("alice", tenant, "actions:write", "report-bot");

        webTestClient.get().uri("/actions/test")
                .header("Authorization", "Bearer " + token)
                .header("X-Tenant-Id", "evil-spoofed-tenant")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tenant").isEqualTo(tenant)
                .jsonPath("$.user").isEqualTo("alice")
                .jsonPath("$.agent").isEqualTo("report-bot");
    }

    @Test
    void burstOverLimit_returns429TooManyRequests() throws Exception {
        String tenant = "tenant-rl-" + UUID.randomUUID();
        String token = signJwt("alice", tenant, "actions:write", "flood-bot");

        int tooManyRequestsCount = 0;
        for (int i = 0; i < 8; i++) {
            int status = webTestClient.get().uri("/actions/test")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .returnResult(String.class)
                    .getStatus()
                    .value();
            if (status == 429) {
                tooManyRequestsCount++;
            }
        }
        assertThat(tooManyRequestsCount).isGreaterThan(0);
    }

    private String signJwt(String sub, String tenantId, String scope, String agentId) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("http://localhost:9100")
                .subject(sub)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim("tenant_id", tenantId)
                .claim("scope", scope)
                .claim("act", Map.of("sub", agentId))
                .build();

        SignedJWT signed = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(RSA_KEY.getKeyID()).build(),
                claims
        );
        signed.sign(new RSASSASigner(RSA_KEY.toRSAPrivateKey()));
        return signed.serialize();
    }
}