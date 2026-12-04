package com.agentgate.auth.controller;

import com.agentgate.auth.dto.TokenResponse;
import com.agentgate.auth.exception.InvalidTokenRequestException;
import com.agentgate.auth.service.TokenService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/oauth2")
public class TokenController {

    public static final String GRANT_TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";

    private final TokenService tokenService;

    public TokenController(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @PostMapping(value = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public TokenResponse token(
            @RequestParam("grant_type") String grantType,
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "client_id", required = false) String clientId,
            @RequestParam(value = "tenant_id", required = false) String tenantId,
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "subject_token", required = false) String subjectToken,
            @RequestParam(value = "actor_token", required = false) String actorToken
    ) {
        if ("password".equals(grantType)) {
            return tokenService.issueUserToken(username, tenantId, scope);
        }
        if ("client_credentials".equals(grantType)) {
            return tokenService.issueAgentToken(clientId, tenantId);
        }
        if (GRANT_TOKEN_EXCHANGE.equals(grantType)) {
            return tokenService.exchangeToken(subjectToken, actorToken, scope);
        }
        throw new InvalidTokenRequestException(HttpStatus.BAD_REQUEST, "Unsupported grant_type: " + grantType);
    }
}