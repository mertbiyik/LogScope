package com.logscope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logscope.domain.LogDocument;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.service.RateLimitService;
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
    "logscope.rate-limit.enabled=true",
    "logscope.rate-limit.capacity=5",
    "logscope.rate-limit.refill-tokens=5",
    "logscope.rate-limit.refill-period-seconds=60",
    "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
    "spring.rabbitmq.listener.simple.retry.max-interval=400ms",
    "logscope.alerting.enabled=false"
})
class RateLimitAndObservabilityIntegrationTest extends PostgresContainerSupport {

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

    @Test
    void rateLimitingActuatorProbesAndLowCardinalityPrometheusMetricsWorkEndToEnd() throws Exception {
        // 1. Public health probes & Prometheus scrape endpoint vs restricted actuator endpoints
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());

        String jwt = registerAndLogin("obs-" + UUID.randomUUID() + "@example.com");

        // Sensitive actuator endpoints remain closed even for authenticated users
        mockMvc.perform(get("/actuator/env")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/actuator/info")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk());

        // 2. Per-project rate limiting (capacity = 5 tokens)
        UUID projectA = createProject(jwt, "Observability Project A");
        UUID projectB = createProject(jwt, "Observability Project B");
        String apiKeyA = createApiKey(jwt, projectA, "agent-a");
        String apiKeyB = createApiKey(jwt, projectB, "agent-b");

        // Single log consumes 1 token -> 4 remaining
        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, apiKeyA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"ERROR","message":"Payment failed","service":"billing-api"}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "5"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "4"));

        // Batch of 3 logs consumes 3 tokens -> 1 remaining
        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, apiKeyA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"INFO","message":"Batch 1","service":"billing-api"},
                                  {"level":"WARN","message":"Batch 2","service":"billing-api"},
                                  {"level":"ERROR","message":"Batch 3","service":"billing-api"}
                                ]
                                """))
                .andExpect(status().isAccepted())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "5"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "1"));

        // Batch of 2 logs exceeds remaining 1 token -> 429 Too Many Requests with headers
        MvcResult rejected = mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, apiKeyA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"INFO","message":"Over quota 1","service":"billing-api"},
                                  {"level":"INFO","message":"Over quota 2","service":"billing-api"}
                                ]
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "5"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "0"))
                .andExpect(header().exists(RateLimitService.HEADER_RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.path").value("/api/v1/logs/batch"))
                .andReturn();
        assertThat(Long.parseLong(rejected.getResponse().getHeader(RateLimitService.HEADER_RETRY_AFTER)))
                .isPositive();

        // Project B has an independent bucket -> still succeeds with 4 remaining
        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, apiKeyB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"INFO","message":"Project B log","service":"orders-api"}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "5"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "4"));

        // 3. Wait for worker to index all 5 accepted logs and verify /actuator/prometheus metrics
        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> {
                    elasticsearchOperations.indexOps(LogDocument.class).refresh();
                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectA)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(4));

                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectB)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(1));
                });

        MvcResult prometheusResult = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();
        String scrape = prometheusResult.getResponse().getContentAsString();

        assertThat(scrape).contains("application=\"logscope\"");
        assertThat(scrape).contains("logscope_logs_ingested_total{application=\"logscope\",type=\"single\"} 2.0");
        assertThat(scrape).contains("logscope_logs_ingested_total{application=\"logscope\",type=\"batch\"} 3.0");
        assertThat(scrape).contains("logscope_logs_indexed_total{application=\"logscope\",level=\"ERROR\"} 2.0");
        assertThat(scrape).contains("logscope_logs_indexed_total{application=\"logscope\",level=\"INFO\"} 2.0");
        assertThat(scrape).contains("logscope_logs_indexed_total{application=\"logscope\",level=\"WARN\"} 1.0");
        assertThat(scrape).contains("logscope_logs_failed_total{application=\"logscope\",stage=\"ingestion\"} 0.0");
        assertThat(scrape).contains("logscope_logs_failed_total{application=\"logscope\",stage=\"worker\"} 0.0");
        assertThat(scrape).contains("logscope_rate_limit_rejected_total{application=\"logscope\"} 1.0");
        assertThat(scrape).contains("logscope_worker_indexing_duration_seconds_count{application=\"logscope\"} 5");

        // Enforce low-cardinality rule: no unbounded identifiers leaked as Prometheus tags
        assertThat(scrape).doesNotContain(projectA.toString());
        assertThat(scrape).doesNotContain(projectB.toString());
        assertThat(scrape).doesNotContain(apiKeyA);
        assertThat(scrape).doesNotContain(apiKeyB);
        assertThat(scrape).doesNotContain("projectId=");
        assertThat(scrape).doesNotContain("apiKey=");
    }

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","fullName":"Obs User"}
                                """.formatted(email)))
                .andExpect(status().isCreated());

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private UUID createProject(String jwt, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","description":"Phase 4 test project"}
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
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("apiKey").asText();
    }
}
