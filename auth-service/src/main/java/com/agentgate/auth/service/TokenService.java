package com.agentgate.auth.service;

import com.agentgate.auth.dto.TokenResponse;
import com.agentgate.auth.exception.InvalidTokenRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TokenService {

    public static final String ACCESS_TOKEN_TYPE = "urn:ietf:params:oauth:token-type:access_token";

    public static final Set<String> ALLOWED_SCOPES = Set.of(
            "actions:write",
            "policies:read",
            "policies:write",
            "budgets:read",
            "budgets:write",
            "audit:read"
    );

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final String issuer;
    private final long userTokenTtlSeconds;
    private final long delegationTokenTtlSeconds;

    public TokenService(
            JwtEncoder jwtEncoder,
            JwtDecoder jwtDecoder,
            @Value("${agentgate.auth.issuer}") String issuer,
            @Value("${agentgate.auth.user-token-ttl-seconds:3600}") long userTokenTtlSeconds,
            @Value("${agentgate.auth.delegation-token-ttl-seconds:300}") long delegationTokenTtlSeconds
    ) {
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.issuer = issuer;
        this.userTokenTtlSeconds = userTokenTtlSeconds;
        this.delegationTokenTtlSeconds = delegationTokenTtlSeconds;
    }

    public TokenResponse issueUserToken(String username, String tenantId, String scope) {
        if (username == null || username.isBlank() || tenantId == null || tenantId.isBlank()) {
            throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "username and tenant_id are required");
        }

        Set<String> requestedScopes = parseScopes(scope);
        if (requestedScopes.isEmpty()) {
            throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "At least one valid scope is required");
        }
        List<String> scopeList = new ArrayList<>(requestedScopes);
        for (int i = 0; i < scopeList.size(); i++) {
            String s = scopeList.get(i);
            if (!ALLOWED_SCOPES.contains(s)) {
                throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "Unknown scope: " + s);
            }
        }
        String normalizedScope = String.join(" ", requestedScopes);
        
//        String normalizedScope = String.join(" ", parseScopes(scope));
        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(username)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(userTokenTtlSeconds))
                .claim("tenant_id", tenantId)
                .claim("token_use", "user")
                .claim("scope", normalizedScope)
                .build();

        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        return new TokenResponse(tokenValue, "Bearer", userTokenTtlSeconds, normalizedScope, ACCESS_TOKEN_TYPE);
    }

    public TokenResponse issueAgentToken(String agentId, String tenantId) {
        if (agentId == null || agentId.isBlank() || tenantId == null || tenantId.isBlank()) {
            throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "client_id and tenant_id are required");
        }
        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(agentId)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(userTokenTtlSeconds))
                .claim("tenant_id", tenantId)
                .claim("token_use", "actor")
                .claim("scope", "agent:act")
                .build();

        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        return new TokenResponse(tokenValue, "Bearer", userTokenTtlSeconds, "agent:act", ACCESS_TOKEN_TYPE);
    }

    public TokenResponse exchangeToken(String subjectToken, String actorToken, String requestedScope) {
        if (subjectToken == null || subjectToken.isBlank()) {
            throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "subject_token is required");
        }
        if (actorToken == null || actorToken.isBlank()) {
            throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "actor_token is required");
        }

        // 1. Verify BOTH tokens' signatures and expiry
        Jwt subjectJwt = decodeOrThrow(subjectToken, "Invalid or expired subject_token");
        Jwt actorJwt = decodeOrThrow(actorToken, "Invalid or expired actor_token");

        // 2. Enforce same-tenant boundary (agent in Tenant B cannot act for user in Tenant A)
        String userTenant = subjectJwt.getClaimAsString("tenant_id");
        String actorTenant = actorJwt.getClaimAsString("tenant_id");
        if (userTenant == null || !userTenant.equals(actorTenant)) {
            throw new InvalidTokenRequestException(HttpStatus.FORBIDDEN, "Cross-tenant token exchange is forbidden");
        }

        String userSub = subjectJwt.getSubject();
        String agentId = actorJwt.getSubject();
        Set<String> parentScopes = parseScopes(subjectJwt.getClaimAsString("scope"));

        // 3. Enforce RFC 8693 scope narrowing (never widen permissions)
        Set<String> finalScopes;
        if (requestedScope == null || requestedScope.isBlank()) {
            finalScopes = parentScopes;
        } else {
            Set<String> requested = parseScopes(requestedScope);
            List<String> requestedList = new ArrayList<>(requested);
            for (int i = 0; i < requestedList.size(); i++) {
                String s = requestedList.get(i);
                if (!parentScopes.contains(s)) {
                    throw new InvalidTokenRequestException(
                            HttpStatus.BAD_REQUEST,
                            "Requested scope '" + s + "' exceeds subject_token permissions"
                    );
                }
            }
            finalScopes = requested;
        }

        // 4. Mint short-lived Delegation JWT with verified `sub` + `act`
        String finalScopeStr = String.join(" ", finalScopes);
        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(userSub)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(delegationTokenTtlSeconds))
                .claim("tenant_id", userTenant)
                .claim("token_use", "delegation")
                .claim("scope", finalScopeStr)
                .claim("act", Map.of("sub", agentId))
                .build();

        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        return new TokenResponse(tokenValue, "Bearer", delegationTokenTtlSeconds, finalScopeStr, ACCESS_TOKEN_TYPE);
    }

    private Jwt decodeOrThrow(String token, String errorMessage) {
        try {
            return jwtDecoder.decode(token);
        } catch (JwtException ex) {
            throw new InvalidTokenRequestException(HttpStatus.UNAUTHORIZED, errorMessage);
        }
    }

    private Set<String> parseScopes(String rawScope) {
        Set<String> result = new LinkedHashSet<>();
        if (rawScope == null || rawScope.isBlank()) {
            return result;
        }
        String[] parts = rawScope.trim().split("\\s+");
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].isBlank()) {
                result.add(parts[i]);
            }
        }
        return result;
    }
}