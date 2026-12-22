package com.logscope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logscope.domain.LogDocument;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.service.AlertEvaluationService;
import com.logscope.support.PostgresContainerSupport;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=integration-test-secret-with-at-least-32-bytes",
    "logscope.security.jwt.expiration-ms=3600000",
    "logscope.alerting.enabled=false",
    "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
    "spring.rabbitmq.listener.simple.retry.max-interval=400ms"
})
class AlertingIntegrationTest extends PostgresContainerSupport {

    @Container
    static final RabbitMQContainer RABBITMQ =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:3-management-alpine"));

    @Container
    static final ElasticsearchContainer ELASTICSEARCH =
            new ElasticsearchContainer(
                    DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:8.18.0"))
                    .withEnv("xpack.security.enabled", "false")
                    .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m");

    @DynamicPropertySource
    static void registerExternalServices(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBITMQ::getHost);
        registry.add("spring.rabbitmq.port", RABBITMQ::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBITMQ::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBITMQ::getAdminPassword);
        registry.add("spring.elasticsearch.uris", () -> {
            String hostAddress = ELASTICSEARCH.getHttpHostAddress();
            return hostAddress.startsWith("http") ? hostAddress : "http://" + hostAddress;
        });
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ElasticsearchOperations elasticsearchOperations;

    @Autowired
    private AlertEvaluationService alertEvaluationService;

    @Test
    void alertRuleTriggersOnceRespectsCooldownEnforcesIsolationAndExposesMetric() throws Exception {
        String jwtA = registerAndLogin("alert-a-" + UUID.randomUUID() + "@example.com");
        String jwtB = registerAndLogin("alert-b-" + UUID.randomUUID() + "@example.com");

        UUID projectId = createProject(jwtA, "Alerting Service");
        String apiKey = createApiKey(jwtA, projectId, "alert-shipper");

        mockMvc.perform(post("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Payment Error Spike",
                                  "level": "ERROR",
                                  "service": "payment-service",
                                  "keyword": "timeout",
                                  "thresholdCount": 2,
                                  "windowMinutes": 15,
                                  "cooldownMinutes": 30
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Payment Error Spike"))
                .andExpect(jsonPath("$.enabled").value(true));

        // Cross-user isolation
        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/events", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtB))
                .andExpect(status().isNotFound());

        // Ingest 2 matching ERROR logs + 1 non-matching INFO log
        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"ERROR","message":"Gateway timeout 1","service":"payment-service"},
                                  {"level":"ERROR","message":"Gateway timeout 2","service":"payment-service"},
                                  {"level":"INFO","message":"Order ok","service":"order-service"}
                                ]
                                """))
                .andExpect(status().isAccepted());

        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> {
                    elasticsearchOperations.indexOps(LogDocument.class).refresh();
                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(3));
                });

        // First evaluation triggers the rule
        alertEvaluationService.evaluateAllEnabledRules();

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/events", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchedCount").value(2))
                .andExpect(jsonPath("$[0].webhookStatus").value("SKIPPED"));

        // Second evaluation within cooldown must NOT create a duplicate event
        alertEvaluationService.evaluateAllEnabledRules();

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/events", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Verify bounded Prometheus metric
        MvcResult prom = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(prom.getResponse().getContentAsString())
                .contains("logscope_alerts_triggered_total{application=\"logscope\",level=\"ERROR\"} 1.0");
    }

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","fullName":"Alert Tester"}
                                """.formatted(email)))
                .andExpect(status().isCreated());

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private UUID createProject(String jwt, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","description":"Alerting E2E project"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private String createApiKey(String jwt, UUID projectId, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("apiKey").asText();
    }
}
