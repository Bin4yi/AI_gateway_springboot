package com.agentgate.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimiterConfig {

    @Bean("tenantKeyResolver")
    public KeyResolver tenantKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(auth -> {
                    String tenantId = auth.getToken().getClaimAsString("tenant_id");
                    return (tenantId != null && !tenantId.isBlank()) ? "tenant:" + tenantId : "unknown";
                })
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    if (exchange.getRequest().getRemoteAddress() != null) {
                        return "ip:" + exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
                    }
                    return "ip:unknown";
                }));
    }
}