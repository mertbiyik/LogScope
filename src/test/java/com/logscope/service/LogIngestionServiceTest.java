package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.logscope.config.RabbitMqProperties;
import com.logscope.domain.LogLevel;
import com.logscope.dto.BatchLogAcceptedResponse;
import com.logscope.dto.LogAcceptedResponse;
import com.logscope.dto.LogEvent;
import com.logscope.dto.LogIngestionRequest;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

@ExtendWith(MockitoExtension.class)
class LogIngestionServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-12-21T12:00:00Z");
    private static final String EXCHANGE = "logscope.logs.exchange";
    private static final String ROUTING_KEY = "logs.ingest";

    @Mock
    private RabbitTemplate rabbitTemplate;

    private SimpleMeterRegistry meterRegistry;
    private LogIngestionService logIngestionService;

    @BeforeEach
    void setUp() {
        RabbitMqProperties properties = new RabbitMqProperties(
                EXCHANGE,
                "logscope.logs.ingest.queue",
                ROUTING_KEY,
                "logscope.logs.dlx",
                "logscope.logs.dlq",
                "logs.dlq");
        Clock clock = Clock.fixed(FIXED_TIME, ZoneOffset.UTC);
        meterRegistry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(meterRegistry);
        logIngestionService = new LogIngestionService(rabbitTemplate, properties, clock, metrics);
    }

    @Test
    void ingestPreservesExplicitTimestampNormalizesFieldsAndPublishesToExchange() {
        UUID projectId = UUID.randomUUID();
        Instant explicitTimestamp = Instant.parse("2026-12-21T11:59:50Z");
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("attempt", 2);
        metadata.put("optionalDetail", null);

        LogIngestionRequest request = new LogIngestionRequest(
                LogLevel.ERROR,
                "Database connection timeout",
                "  payment-service  ",
                explicitTimestamp,
                "  trace-xyz-999  ",
                metadata);

        LogAcceptedResponse response = logIngestionService.ingest(projectId, request);

        assertThat(response.accepted()).isEqualTo(1);
        assertThat(response.eventId()).isNotNull();

        ArgumentCaptor<LogEvent> captor = ArgumentCaptor.forClass(LogEvent.class);
        verify(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(ROUTING_KEY), captor.capture());

        LogEvent event = captor.getValue();
        assertThat(event.eventId()).isEqualTo(response.eventId());
        assertThat(event.projectId()).isEqualTo(projectId);
        assertThat(event.level()).isEqualTo(LogLevel.ERROR);
        assertThat(event.message()).isEqualTo("Database connection timeout");
        assertThat(event.service()).isEqualTo("payment-service");
        assertThat(event.timestamp()).isEqualTo(explicitTimestamp);
        assertThat(event.receivedAt()).isEqualTo(FIXED_TIME);
        assertThat(event.traceId()).isEqualTo("trace-xyz-999");
        assertThat(event.metadata()).containsEntry("attempt", 2).containsEntry("optionalDetail", null);
        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_INGESTED_METRIC)
                .tag("type", LogScopeMetrics.TYPE_SINGLE).counter().count()).isEqualTo(1.0);
    }

    @Test
    void ingestDefaultsMissingTimestampFromClockAndCleansBlankOptionalFields() {
        UUID projectId = UUID.randomUUID();
        LogIngestionRequest request = new LogIngestionRequest(
                LogLevel.INFO,
                "User signed in",
                "auth-api",
                null,
                "   ",
                Map.of());

        LogAcceptedResponse response = logIngestionService.ingest(projectId, request);

        ArgumentCaptor<LogEvent> captor = ArgumentCaptor.forClass(LogEvent.class);
        verify(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(ROUTING_KEY), captor.capture());

        LogEvent event = captor.getValue();
        assertThat(event.eventId()).isEqualTo(response.eventId());
        assertThat(event.projectId()).isEqualTo(projectId);
        assertThat(event.timestamp()).isEqualTo(FIXED_TIME);
        assertThat(event.receivedAt()).isEqualTo(FIXED_TIME);
        assertThat(event.traceId()).isNull();
        assertThat(event.metadata()).isNull();
    }

    @Test
    void ingestBatchPublishesAllEventsInOrderWithAuthenticatedProjectId() {
        UUID projectId = UUID.randomUUID();
        List<LogIngestionRequest> batch = List.of(
                new LogIngestionRequest(LogLevel.WARN, "Slow query", "order-service", null, "t-1", null),
                new LogIngestionRequest(LogLevel.FATAL, "Out of memory", "worker-node", null, "t-2", Map.of("heapMb", 512)));

        BatchLogAcceptedResponse response = logIngestionService.ingestBatch(projectId, batch);

        assertThat(response.accepted()).isEqualTo(2);
        assertThat(response.eventIds()).hasSize(2).doesNotHaveDuplicates();

        ArgumentCaptor<LogEvent> captor = ArgumentCaptor.forClass(LogEvent.class);
        verify(rabbitTemplate, times(2)).convertAndSend(eq(EXCHANGE), eq(ROUTING_KEY), captor.capture());

        List<LogEvent> published = captor.getAllValues();
        assertThat(published).hasSize(2);
        assertThat(published.get(0).eventId()).isEqualTo(response.eventIds().get(0));
        assertThat(published.get(0).projectId()).isEqualTo(projectId);
        assertThat(published.get(0).level()).isEqualTo(LogLevel.WARN);
        assertThat(published.get(1).eventId()).isEqualTo(response.eventIds().get(1));
        assertThat(published.get(1).projectId()).isEqualTo(projectId);
        assertThat(published.get(1).level()).isEqualTo(LogLevel.FATAL);
        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_INGESTED_METRIC)
                .tag("type", LogScopeMetrics.TYPE_BATCH).counter().count()).isEqualTo(2.0);
    }

    @Test
    void ingestFailureIncrementsFailedMetricAndRethrows() {
        UUID projectId = UUID.randomUUID();
        LogIngestionRequest request = new LogIngestionRequest(
                LogLevel.ERROR, "Broker down", "orders", null, null, null);
        doThrow(new IllegalStateException("RabbitMQ unreachable"))
                .when(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(ROUTING_KEY), any(LogEvent.class));

        assertThatThrownBy(() -> logIngestionService.ingest(projectId, request))
                .isInstanceOf(IllegalStateException.class);

        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_FAILED_METRIC)
                .tag("stage", LogScopeMetrics.STAGE_INGESTION).counter().count()).isEqualTo(1.0);
    }
}
