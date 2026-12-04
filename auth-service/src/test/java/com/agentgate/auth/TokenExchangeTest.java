package com.agentgate.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static com.agentgate.auth.controller.TokenController.GRANT_TOKEN_EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TokenExchangeTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void jwksEndpoint_exposesPublicKeyOnly() throws Exception {
        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    @Test
    void tokenExchange_validSubjectAndActor_mintsNarrowedDelegationJwt() throws Exception {
        String userJwt = requestUserToken("alice", "acme", "actions:write policies:read");
        String actorJwt = requestAgentToken("report-bot", "acme");

        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", GRANT_TOKEN_EXCHANGE)
                        .param("subject_token", userJwt)
                        .param("actor_token", actorJwt)
                        .param("scope", "actions:write"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.scope").value("actions:write"))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        Jwt delegated = jwtDecoder.decode(json.get("access_token").asText());

        assertThat(delegated.getSubject()).isEqualTo("alice");
        assertThat(delegated.getClaimAsString("tenant_id")).isEqualTo("acme");
        assertThat(delegated.getClaimAsString("scope")).isEqualTo("actions:write");
        Map<String, Object> act = delegated.getClaim("act");
        assertThat(act).containsEntry("sub", "report-bot");
    }

    @Test
    void tokenExchange_wideningScope_returns400() throws Exception {
        String userJwt = requestUserToken("alice", "acme", "actions:write");
        String actorJwt = requestAgentToken("report-bot", "acme");

        mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", GRANT_TOKEN_EXCHANGE)
                        .param("subject_token", userJwt)
                        .param("actor_token", actorJwt)
                        .param("scope", "actions:write policies:write"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tokenExchange_crossTenantActor_returns403() throws Exception {
        String userJwt = requestUserToken("alice", "tenant-a", "actions:write");
        String rogueActorJwt = requestAgentToken("rogue-bot", "tenant-b");

        mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", GRANT_TOKEN_EXCHANGE)
                        .param("subject_token", userJwt)
                        .param("actor_token", rogueActorJwt)
                        .param("scope", "actions:write"))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenExchange_invalidActorToken_returns401() throws Exception {
        String userJwt = requestUserToken("alice", "acme", "actions:write");

        mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", GRANT_TOKEN_EXCHANGE)
                        .param("subject_token", userJwt)
                        .param("actor_token", "not-a-valid-jwt")
                        .param("scope", "actions:write"))
                .andExpect(status().isUnauthorized());
    }

    private String requestUserToken(String user, String tenant, String scope) throws Exception {
        MvcResult res = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "password")
                        .param("username", user)
                        .param("tenant_id", tenant)
                        .param("scope", scope))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("access_token").asText();
    }

    private String requestAgentToken(String agentId, String tenant) throws Exception {
        MvcResult res = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", agentId)
                        .param("tenant_id", tenant))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("access_token").asText();
    }
}