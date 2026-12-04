package com.agentgate.orchestrator.config;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class RestClientConfig {

    @Bean("policyRestClient")
    public RestClient policyRestClient(
            RestClient.Builder builder,
            @Value("${agentgate.policy.base-url}") String baseUrl,
            @Value("${agentgate.http.connect-timeout-ms:1000}") long connectTimeoutMs,
            @Value("${agentgate.http.read-timeout-ms:2000}") long readTimeoutMs
    ) {
        return builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory(connectTimeoutMs, readTimeoutMs))
                .requestInterceptor(correlationIdInterceptor())
                .build();
    }

    @Bean("budgetRestClient")
    public RestClient budgetRestClient(
            RestClient.Builder builder,
            @Value("${agentgate.budget.base-url}") String baseUrl,
            @Value("${agentgate.http.connect-timeout-ms:1000}") long connectTimeoutMs,
            @Value("${agentgate.http.read-timeout-ms:2000}") long readTimeoutMs
    ) {
        return builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory(connectTimeoutMs, readTimeoutMs))
                .requestInterceptor(correlationIdInterceptor())
                .build();
    }

    private ClientHttpRequestFactory requestFactory(long connectTimeoutMs, long readTimeoutMs) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return factory;
    }

    private ClientHttpRequestInterceptor correlationIdInterceptor() {
        return (request, body, execution) -> {
            String cid = MDC.get("correlationId");
            if (cid != null && !cid.isBlank()) {
                request.getHeaders().set("X-Correlation-Id", cid);
            }
            return execution.execute(request, body);
        };
    }
}