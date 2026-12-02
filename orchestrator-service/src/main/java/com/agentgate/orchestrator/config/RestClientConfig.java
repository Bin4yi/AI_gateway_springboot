package com.agentgate.orchestrator.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient policyRestClient(
            RestClient.Builder builder,
            @Value("${agentgate.policy.base-url}") String baseUrl
    ) {
        return builder.clone().baseUrl(baseUrl).build();
    }

    @Bean
    public RestClient budgetRestClient(
            RestClient.Builder builder,
            @Value("${agentgate.budget.base-url}") String baseUrl
    ) {
        return builder.clone().baseUrl(baseUrl).build();
    }
}