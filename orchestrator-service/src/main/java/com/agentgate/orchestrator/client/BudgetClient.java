package com.agentgate.orchestrator.client;

import com.agentgate.orchestrator.client.dto.ReserveRequest;
import com.agentgate.orchestrator.client.dto.ReserveResponse;
import com.agentgate.orchestrator.exception.DownstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Optional;

@Component
public class BudgetClient {

    private static final Logger log = LoggerFactory.getLogger(BudgetClient.class);

    private final RestClient restClient;

    public BudgetClient(@Qualifier("budgetRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Retry(name = "budget")
    @CircuitBreaker(name = "budget", fallbackMethod = "reserveFallback")
    public Optional<ReserveResponse> reserve(String tenantId, String actionId, long amount) {
        try {
            ReserveResponse response = restClient.post()
                    .uri("/budgets/{tenantId}/reserve", tenantId)
                    .header("Idempotency-Key", actionId)
                    .body(new ReserveRequest(actionId, amount))
                    .retrieve()
                    .body(ReserveResponse.class);
            return Optional.ofNullable(response);
        } catch (HttpClientErrorException.Conflict e) {
            return Optional.empty();
        }
    }

    private Optional<ReserveResponse> reserveFallback(
            String tenantId, String actionId, long amount, Throwable ex) {
        log.warn("Budget reserve failed closed for tenant={} actionId={}: {}",
                tenantId, actionId, ex.getMessage());
        throw new DownstreamUnavailableException("Budget service unavailable (fail-closed)", ex);
    }
}