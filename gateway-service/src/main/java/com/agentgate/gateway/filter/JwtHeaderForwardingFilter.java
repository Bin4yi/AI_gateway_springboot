package com.agentgate.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;

@Component
public class JwtHeaderForwardingFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(auth -> {
                    Jwt jwt = auth.getToken();
                    String tenantId = jwt.getClaimAsString("tenant_id");
                    String userId = jwt.getSubject();
                    String agentId = extractAgentId(jwt);

                    ServerHttpRequest mutated = exchange.getRequest().mutate()
                            .headers(h -> {
                                // Strip any spoofed headers from untrusted callers first
                                h.remove("X-Tenant-Id");
                                h.remove("X-User-Id");
                                h.remove("X-Agent-Id");
                                if (tenantId != null) h.add("X-Tenant-Id", tenantId);
                                if (userId != null) h.add("X-User-Id", userId);
                                if (agentId != null) h.add("X-Agent-Id", agentId);
                            })
                            .build();
                    return exchange.mutate().request(mutated).build();
                })
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }

    private String extractAgentId(Jwt jwt) {
        Object actClaim = jwt.getClaim("act");
        if (actClaim instanceof Map<?, ?> actMap && actMap.get("sub") != null) {
            return String.valueOf(actMap.get("sub"));
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 1;
    }
}