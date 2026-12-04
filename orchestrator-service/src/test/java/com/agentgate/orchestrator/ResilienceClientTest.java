package com.agentgate.orchestrator;

import com.agentgate.orchestrator.client.BudgetClient;
import com.agentgate.orchestrator.client.PolicyClient;
import com.agentgate.orchestrator.client.dto.ReserveResponse;
import com.agentgate.orchestrator.exception.DownstreamUnavailableException;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "agentgate.tool.failure-rate=0.0",
        "agentgate.http.connect-timeout-ms=500",
        "agentgate.http.read-timeout-ms=500",
        "resilience4j.retry.configs.default.waitDuration=20ms",
        "resilience4j.circuitbreaker.configs.default.slidingWindowSize=5",
        "resilience4j.circuitbreaker.configs.default.minimumNumberOfCalls=5",
        "resilience4j.circuitbreaker.configs.default.failureRateThreshold=50"
})
class ResilienceClientTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final HttpServer MOCK_SERVER;
    static final AtomicInteger BUDGET_CALLS = new AtomicInteger();
    static final AtomicInteger POLICY_CALLS = new AtomicInteger();
    static final AtomicReference<String> BUDGET_MODE = new AtomicReference<>("RETRY_THEN_OK");
    static final AtomicReference<String> POLICY_MODE = new AtomicReference<>("ALWAYS_500");

    static {
        POSTGRES.start();
        try {
            MOCK_SERVER = HttpServer.create(new InetSocketAddress(0), 0);

            MOCK_SERVER.createContext("/budgets/", exchange -> {
                int call = BUDGET_CALLS.incrementAndGet();
                String mode = BUDGET_MODE.get();
                if ("CONFLICT_409".equals(mode)) {
                    respond(exchange, 409, "{\"detail\":\"Not enough budget\"}");
                } else if ("RETRY_THEN_OK".equals(mode) && call < 3) {
                    respond(exchange, 500, "{\"detail\":\"Transient failure\"}");
                } else {
                    respond(exchange, 200,
                            "{\"reservationId\":\"11111111-1111-1111-1111-111111111111\","
                                    + "\"id\":\"11111111-1111-1111-1111-111111111111\","
                                    + "\"tenantId\":\"t1\",\"actionId\":\"a1\","
                                    + "\"estimatedAmount\":10,\"status\":\"HELD\"}");
                }
            });

            MOCK_SERVER.createContext("/policies/check", exchange -> {
                POLICY_CALLS.incrementAndGet();
                if ("ALWAYS_500".equals(POLICY_MODE.get())) {
                    respond(exchange, 500, "{\"detail\":\"Policy DB down\"}");
                } else {
                    respond(exchange, 200, "{\"allowed\":true,\"reason\":\"ok\"}");
                }
            });

            MOCK_SERVER.start();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to start mock HTTP server", e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @DynamicPropertySource
    static void registerUrls(DynamicPropertyRegistry registry) {
        String baseUrl = "http://localhost:" + MOCK_SERVER.getAddress().getPort();
        registry.add("agentgate.policy.base-url", () -> baseUrl);
        registry.add("agentgate.budget.base-url", () -> baseUrl);
    }

    @Autowired
    private BudgetClient budgetClient;

    @Autowired
    private PolicyClient policyClient;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void resetState() {
        BUDGET_CALLS.set(0);
        POLICY_CALLS.set(0);
        circuitBreakerRegistry.circuitBreaker("budget").reset();
        circuitBreakerRegistry.circuitBreaker("policy").reset();
    }

    @Test
    void budgetClient_retriesTransient500AndSucceeds() {
        BUDGET_MODE.set("RETRY_THEN_OK");

        Optional<ReserveResponse> result = budgetClient.reserve("t1", "act-retry-1", 10L);

        assertThat(result).isPresent();
        assertThat(BUDGET_CALLS.get()).isEqualTo(3);
    }

    @Test
    void budgetClient_doesNotRetry409Conflict() {
        BUDGET_MODE.set("CONFLICT_409");

        Optional<ReserveResponse> result = budgetClient.reserve("t1", "act-409-1", 10L);

        assertThat(result).isEmpty();
        assertThat(BUDGET_CALLS.get()).isEqualTo(1);
    }

    @Test
    void policyClient_opensCircuitBreakerAndFailsClosed() {
        POLICY_MODE.set("ALWAYS_500");

        // Trigger enough failures to trip the circuit breaker OPEN
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> policyClient.isAllowed("t1", "bot", "send_email"))
                    .isInstanceOf(DownstreamUnavailableException.class);
        }

        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker("policy");
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        int callsWhenOpened = POLICY_CALLS.get();

        // Next call must fail closed immediately WITHOUT hitting the mock HTTP server
        assertThatThrownBy(() -> policyClient.isAllowed("t1", "bot", "send_email"))
                .isInstanceOf(DownstreamUnavailableException.class);
        assertThat(POLICY_CALLS.get()).isEqualTo(callsWhenOpened);
    }
}