package com.agentgate.orchestrator.client;

import com.agentgate.orchestrator.client.dto.CheckRequest;
import com.agentgate.orchestrator.client.dto.CheckResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PolicyClient {

    private final RestClient restClient;

    public PolicyClient(@Qualifier("policyRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public boolean isAllowed(String tenantId, String agentId, String tool) {
        CheckResponse response = restClient.post()
                .uri("/policies/check")
                .body(new CheckRequest(tenantId, agentId, tool))
                .retrieve()
                .body(CheckResponse.class);
        return response != null && response.allowed();
    }
}