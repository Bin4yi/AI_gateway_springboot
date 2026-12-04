package com.agentgate.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfig {

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(ex -> ex
                        .pathMatchers("/oauth2/**", "/.well-known/**", "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .pathMatchers("/actions/**").hasAuthority("SCOPE_actions:write")
                        .pathMatchers("/policies/**").hasAnyAuthority("SCOPE_policies:read", "SCOPE_policies:write")
                        .pathMatchers("/budgets/**").hasAnyAuthority("SCOPE_budgets:read", "SCOPE_budgets:write")
                        .pathMatchers("/audit/**").hasAuthority("SCOPE_audit:read")
                        .anyExchange().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}