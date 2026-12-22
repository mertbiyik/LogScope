package com.logscope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logscope.config.RabbitMqProperties;
import com.logscope.domain.LogLevel;
import com.logscope.dto.LogEvent;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.support.PostgresContainerSupport;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=integration-test-secret-with-at-least-32-bytes",
    "logscope.security.jwt.expiration-ms=3600000",
    "spring.rabbitmq.listener.simple.auto-startup=false",
    "logscope.elasticsearch.initialize-index=false",
    "logscope.alerting.enabled=false"
})
class LogIngestionIntegrationTest extends PostgresContainerSupport {

    @Container
    static final RabbitMQContainer RABBITMQ =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:3-management-alpine"));

    @DynamicPropertySource
    static void registerRabbitMqProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBITMQ::getHost);
        registry.add("spring.rabbitmq.port", RABBITMQ::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBITMQ::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBITMQ::getAdminPassword);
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

    @Test
    void singleAndBatchLogIngestionPublishNormalizedJsonEventsToRabbitMqAndEnforceRevocation() throws Exception {
        String email = "ingest-" + UUID.randomUUID() + "@example.com";
        String jwt = registerAndLogin(email);

        MvcResult projectResult = mockMvc.perform(post("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Orders Platform","description":"Order microservices"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projectResult.getResponse().getContentAsString()).get("id").asText();

        MvcResult keyResult = mockMvc.perform(post("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"orders-shipper"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode keyJson = objectMapper.readTree(keyResult.getResponse().getContentAsString());
        String keyId = keyJson.get("id").asText();
        String rawApiKey = keyJson.get("apiKey").asText();

        amqpAdmin.purgeQueue(rabbitMqProperties.queue(), false);
        assertThat(amqpAdmin.getQueueProperties(rabbitMqProperties.queue())).isNotNull();
        assertThat(amqpAdmin.getQueueProperties(rabbitMqProperties.dlq())).isNotNull();

        MvcResult ingestResult = mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, rawApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "level": "ERROR",
                                  "message": "Payment gateway timeout",
                                  "service": "billing-worker",
                                  "traceId": "trace-order-42",
                                  "metadata": {"orderId": 42, "region": "eu-central"}
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.eventId").isNotEmpty())
                .andReturn();

        String eventId = objectMapper.readTree(ingestResult.getResponse().getContentAsString())
                .get("eventId")
                .asText();

        Message rawMessage = rabbitTemplate.receive(rabbitMqProperties.queue(), 5_000);
        assertThat(rawMessage).isNotNull();
        assertThat(rawMessage.getMessageProperties().getContentType()).contains("json");

        JsonNode payload = objectMapper.readTree(rawMessage.getBody());
        assertThat(payload.get("eventId").asText()).isEqualTo(eventId);
        assertThat(payload.get("projectId").asText()).isEqualTo(projectId);
        assertThat(payload.get("level").asText()).isEqualTo("ERROR");
        assertThat(payload.get("message").asText()).isEqualTo("Payment gateway timeout");
        assertThat(payload.get("service").asText()).isEqualTo("billing-worker");
        assertThat(payload.get("traceId").asText()).isEqualTo("trace-order-42");
        assertThat(payload.get("metadata").get("orderId").asInt()).isEqualTo(42);
        assertThat(payload.get("metadata").get("region").asText()).isEqualTo("eu-central");
        assertThat(payload.get("timestamp").isTextual()).isTrue();
        assertThat(payload.get("receivedAt").isTextual()).isTrue();
        assertThat(Instant.parse(payload.get("timestamp").asText())).isNotNull();
        assertThat(Instant.parse(payload.get("receivedAt").asText())).isNotNull();

        Object converted = rabbitTemplate.getMessageConverter().fromMessage(rawMessage);
        assertThat(converted).isInstanceOf(LogEvent.class);
        LogEvent logEvent = (LogEvent) converted;
        assertThat(logEvent.projectId()).isEqualTo(UUID.fromString(projectId));
        assertThat(logEvent.level()).isEqualTo(LogLevel.ERROR);

        MvcResult batchResult = mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, rawApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level": "INFO", "message": "Batch item 1", "service": "orders-api"},
                                  {"level": "WARN", "message": "Batch item 2", "service": "orders-api"}
                                ]
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(2))
                .andExpect(jsonPath("$.eventIds.length()").value(2))
                .andReturn();

        JsonNode batchIds = objectMapper.readTree(batchResult.getResponse().getContentAsString()).get("eventIds");
        Message batchMsg1 = rabbitTemplate.receive(rabbitMqProperties.queue(), 5_000);
        Message batchMsg2 = rabbitTemplate.receive(rabbitMqProperties.queue(), 5_000);
        assertThat(batchMsg1).isNotNull();
        assertThat(batchMsg2).isNotNull();
        assertThat(objectMapper.readTree(batchMsg1.getBody()).get("eventId").asText())
                .isEqualTo(batchIds.get(0).asText());
        assertThat(objectMapper.readTree(batchMsg2.getBody()).get("eventId").asText())
                .isEqualTo(batchIds.get(1).asText());

        mockMvc.perform(get("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty());

        mockMvc.perform(delete("/api/v1/projects/{projectId}/api-keys/{keyId}", projectId, keyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, rawApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level": "INFO", "message": "Should be rejected", "service": "billing-worker"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        assertThat(rabbitTemplate.receive(rabbitMqProperties.queue(), 500)).isNull();
    }

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","fullName":"Ingest Tester"}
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
}
