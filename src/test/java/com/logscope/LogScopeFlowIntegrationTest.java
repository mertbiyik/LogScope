package com.logscope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logscope.service.ApiKeyService;
import com.logscope.support.PostgresContainerSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=integration-test-secret-with-at-least-32-bytes",
    "logscope.security.jwt.expiration-ms=3600000",
    "spring.rabbitmq.password=unused-in-flow-test",
    "spring.rabbitmq.listener.simple.auto-startup=false",
    "logscope.elasticsearch.initialize-index=false",
    "logscope.alerting.enabled=false"
})
class LogScopeFlowIntegrationTest extends PostgresContainerSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApiKeyService apiKeyService;

    @Test
    void fullAuthProjectIsolationAndApiKeyLifecycle() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized());

        String emailA = "flow-a-" + UUID.randomUUID() + "@example.com";
        String emailB = "flow-b-" + UUID.randomUUID() + "@example.com";

        String tokenA = registerAndLogin(emailA, "Alice Flow");
        String tokenB = registerAndLogin(emailB, "Bob Flow");

        MvcResult createdProject = mockMvc.perform(post("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Core API","description":"Main service"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(createdProject.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/v1/projects/{projectId}", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"stolen"}
                                """))
                .andExpect(status().isNotFound());

        MvcResult createdKey = mockMvc.perform(post("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"collector"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode keyJson = objectMapper.readTree(createdKey.getResponse().getContentAsString());
        String keyId = keyJson.get("id").asText();
        String rawApiKey = keyJson.get("apiKey").asText();

        assertThat(apiKeyService.authenticate(rawApiKey)).isPresent();

        mockMvc.perform(get("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(keyId))
                .andExpect(jsonPath("$[0].apiKey").doesNotExist())
                .andExpect(jsonPath("$[0].keyHash").doesNotExist());

        mockMvc.perform(delete("/api/v1/projects/{projectId}/api-keys/{keyId}", projectId, keyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        assertThat(apiKeyService.authenticate(rawApiKey)).isEmpty();
    }

    private String registerAndLogin(String email, String fullName) throws Exception {
        String registerBody = objectMapper.writeValueAsString(new RegisterPayload(email, "password123", fullName));
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated());

        String loginBody = objectMapper.writeValueAsString(new LoginPayload(email, "password123"));
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private record RegisterPayload(String email, String password, String fullName) {
    }

    private record LoginPayload(String email, String password) {
    }
}
