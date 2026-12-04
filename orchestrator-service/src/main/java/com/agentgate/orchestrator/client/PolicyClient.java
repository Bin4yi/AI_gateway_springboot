package com.agentgate.orchestrator.client;

import com.agentgate.orchestrator.client.dto.CheckRequest;
import com.agentgate.orchestrator.client.dto.CheckResponse;
import com.agentgate.orchestrator.exception.DownstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PolicyClient {

    private static final Logger log = LoggerFactory.getLogger(PolicyClient.class);

    private final RestClient restClient;

    public PolicyClient(@Qualifier("policyRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Retry(name = "policy")
    @CircuitBreaker(name = "policy", fallbackMethod = "isAllowedFallback")
    public boolean isAllowed(String tenantId, String agentId, String tool) {
        CheckResponse response = restClient.post()
                .uri("/policies/check")
                .body(new CheckRequest(tenantId, agentId, tool))
                .retrieve()
                .body(CheckResponse.class);
        return response != null && response.allowed();
    }

    private boolean isAllowedFallback(String tenantId, String agentId, String tool, Throwable ex) {
        log.warn("Policy check failed closed for tenant={} agent={} tool={}: {}",
                tenantId, agentId, tool, ex.getMessage());
        throw new DownstreamUnavailableException("Policy service unavailable (fail-closed)", ex);
    }
}