package com.logscope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logscope.config.RabbitMqProperties;
import com.logscope.domain.LogDocument;
import com.logscope.domain.LogLevel;
import com.logscope.dto.LogEvent;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.support.PostgresContainerSupport;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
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
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=integration-test-secret-with-at-least-32-bytes",
    "logscope.security.jwt.expiration-ms=3600000",
    "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
    "spring.rabbitmq.listener.simple.retry.max-interval=400ms",
    "logscope.alerting.enabled=false"
})
class LogPipelineIntegrationTest extends PostgresContainerSupport {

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
    static void registerMessagingAndSearchProperties(DynamicPropertyRegistry registry) {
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
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitMqProperties rabbitMqProperties;

    @Autowired
    private ElasticsearchOperations elasticsearchOperations;

    @Test
    void endToEndPipelineIdempotencyTenantIsolationAndDlqRouting() throws Exception {
        Map<String, Object> mapping = elasticsearchOperations.indexOps(LogDocument.class).getMapping();
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) mapping.get("properties");
        assertThat(properties).containsKeys("projectId", "level", "service", "message", "timestamp");
        assertThat(((Map<?, ?>) properties.get("projectId")).get("type")).isEqualTo("keyword");
        assertThat(((Map<?, ?>) properties.get("level")).get("type")).isEqualTo("keyword");
        assertThat(((Map<?, ?>) properties.get("service")).get("type")).isEqualTo("keyword");

        String jwtOwnerA = registerAndLogin("pipeline-a-" + UUID.randomUUID() + "@example.com");
        String jwtOwnerB = registerAndLogin("pipeline-b-" + UUID.randomUUID() + "@example.com");

        UUID projectId = createProject(jwtOwnerA, "Checkout Platform");
        String rawApiKey = createApiKey(jwtOwnerA, projectId, "checkout-collector");

        // Verify empty project search & stats succeed immediately before any document is indexed
        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));

        // 1. Ingest batch via X-API-Key -> RabbitMQ -> Worker -> Elasticsearch
        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, rawApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {
                                    "level": "ERROR",
                                    "message": "Payment gateway timeout for order 501",
                                    "service": "payment-service",
                                    "timestamp": "2026-12-21T10:15:00Z",
                                    "traceId": "tr-501",
                                    "metadata": {"orderId": 501}
                                  },
                                  {
                                    "level": "INFO",
                                    "message": "Order 502 completed successfully",
                                    "service": "order-service",
                                    "timestamp": "2026-12-21T10:30:00Z",
                                    "traceId": "tr-502"
                                  },
                                  {
                                    "level": "FATAL",
                                    "message": "Database pool exhausted during payment",
                                    "service": "payment-service",
                                    "timestamp": "2026-12-21T11:05:00Z",
                                    "traceId": "tr-503"
                                  }
                                ]
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(3));

        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> {
                    elasticsearchOperations.indexOps(LogDocument.class).refresh();
                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(3));
                });

        // Full-text search + filter + time-range validation
        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA)
                        .param("q", "timeout")
                        .param("level", "error")
                        .param("service", "payment-service")
                        .param("from", "2026-12-21T10:00:00Z")
                        .param("to", "2026-12-21T10:45:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].traceId").value("tr-501"))
                .andExpect(jsonPath("$.items[0].metadata.orderId").value(501));

        // Aggregations / Stats validation (2 errors out of 3: ERROR + FATAL)
        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA)
                        .param("from", "2026-12-21T10:00:00Z")
                        .param("to", "2026-12-21T12:00:00Z")
                        .param("interval", "1h"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(3))
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.byLevel.ERROR").value(1))
                .andExpect(jsonPath("$.byLevel.FATAL").value(1))
                .andExpect(jsonPath("$.byLevel.INFO").value(1))
                .andExpect(jsonPath("$.byService['payment-service']").value(2))
                .andExpect(jsonPath("$.byService['order-service']").value(1))
                .andExpect(jsonPath("$.buckets.length()").value(2));

        // Invalid range / interval returns 400 Bad Request
        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA)
                        .param("from", "2026-12-21T13:00:00Z")
                        .param("to", "2026-12-21T12:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA)
                        .param("interval", "99d"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // 2. Idempotency: publish the exact same eventId twice -> totalElements increases by 1 (3 -> 4), not 2
        UUID duplicateEventId = UUID.randomUUID();
        Instant duplicateTime = Instant.parse("2026-12-21T11:30:00Z");
        LogEvent firstDelivery = new LogEvent(
                duplicateEventId,
                projectId,
                LogLevel.WARN,
                "Idempotent warning delivery v1",
                "order-service",
                duplicateTime,
                duplicateTime,
                "tr-dup",
                null);
        LogEvent redelivery = new LogEvent(
                duplicateEventId,
                projectId,
                LogLevel.WARN,
                "Idempotent warning delivery v2",
                "order-service",
                duplicateTime,
                duplicateTime,
                "tr-dup",
                null);

        rabbitTemplate.convertAndSend(rabbitMqProperties.exchange(), rabbitMqProperties.routingKey(), firstDelivery);
        rabbitTemplate.convertAndSend(rabbitMqProperties.exchange(), rabbitMqProperties.routingKey(), redelivery);

        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> {
                    elasticsearchOperations.indexOps(LogDocument.class).refresh();
                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA)
                                    .param("q", "v2"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(1));

                    mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerA))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(4));
                });

        // 3. Tenant isolation: Owner B receives 404 Not Found on Owner A's project logs & stats
        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtOwnerB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // 4. DLQ routing: poison/unparsable JSON message is routed to logscope.logs.dlq
        amqpAdmin.purgeQueue(rabbitMqProperties.dlq(), false);

        Message poisonMessage = MessageBuilder
                .withBody("{corrupted-json-payload".getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build();
        rabbitTemplate.send(rabbitMqProperties.exchange(), rabbitMqProperties.routingKey(), poisonMessage);

        Message deadLettered = rabbitTemplate.receive(rabbitMqProperties.dlq(), 10_000);
        assertThat(deadLettered).isNotNull();
        assertThat(new String(deadLettered.getBody(), StandardCharsets.UTF_8)).isEqualTo("{corrupted-json-payload");
    }

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","fullName":"Pipeline User"}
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
                                {"name":"%s","description":"E2E pipeline project"}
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
