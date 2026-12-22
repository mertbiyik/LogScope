package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.LogDocument;
import com.logscope.domain.LogLevel;
import com.logscope.dto.LogEvent;
import com.logscope.repository.LogDocumentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

@ExtendWith(MockitoExtension.class)
class LogIngestionWorkerTest {

    private static final Instant TIMESTAMP = Instant.parse("2026-12-21T14:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-21T14:00:01Z");

    @Mock
    private LogDocumentRepository logDocumentRepository;

    private SimpleMeterRegistry meterRegistry;
    private LogIngestionWorker worker;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(meterRegistry);
        worker = new LogIngestionWorker(logDocumentRepository, metrics);
    }

    @Test
    void consumeMapsEventIdToDocumentIdIndexesDocumentAndRecordsMetrics() {
        UUID eventId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        LogEvent event = new LogEvent(
                eventId,
                projectId,
                LogLevel.ERROR,
                "Database connection lost",
                "orders-service",
                TIMESTAMP,
                RECEIVED_AT,
                "trace-001",
                Map.of("attempt", 3));

        worker.consume(event);

        ArgumentCaptor<LogDocument> captor = ArgumentCaptor.forClass(LogDocument.class);
        verify(logDocumentRepository).save(captor.capture());

        LogDocument saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(eventId.toString());
        assertThat(saved.getProjectId()).isEqualTo(projectId.toString());
        assertThat(saved.getLevel()).isEqualTo("ERROR");
        assertThat(saved.getService()).isEqualTo("orders-service");
        assertThat(saved.getMessage()).isEqualTo("Database connection lost");
        assertThat(saved.getTimestamp()).isEqualTo(TIMESTAMP);
        assertThat(saved.getReceivedAt()).isEqualTo(RECEIVED_AT);
        assertThat(saved.getTraceId()).isEqualTo("trace-001");
        assertThat(saved.getMetadata()).containsEntry("attempt", 3);

        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_INDEXED_METRIC)
                .tag("level", "ERROR").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get(LogScopeMetrics.WORKER_INDEXING_DURATION_METRIC)
                .timer().count()).isEqualTo(1L);
    }

    @Test
    void consumePropagatesRepositoryFailureAndRecordsWorkerFailureMetric() {
        LogEvent event = new LogEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LogLevel.WARN,
                "High CPU usage",
                "worker-service",
                TIMESTAMP,
                RECEIVED_AT,
                null,
                null);
        when(logDocumentRepository.save(any(LogDocument.class)))
                .thenThrow(new IllegalStateException("Elasticsearch cluster unavailable"));

        assertThatThrownBy(() -> worker.consume(event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Elasticsearch cluster unavailable");

        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_FAILED_METRIC)
                .tag("stage", LogScopeMetrics.STAGE_WORKER).counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get(LogScopeMetrics.WORKER_INDEXING_DURATION_METRIC)
                .timer().count()).isEqualTo(1L);
    }

    @Test
    void consumeRejectsMalformedPayloadWithoutRequeueAndRecordsFailureMetric() {
        assertThatThrownBy(() -> worker.consume(null))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);

        LogEvent missingEventId = new LogEvent(
                null, UUID.randomUUID(), LogLevel.INFO, "msg", "svc", TIMESTAMP, RECEIVED_AT, null, null);
        assertThatThrownBy(() -> worker.consume(missingEventId))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);

        LogEvent blankMessage = new LogEvent(
                UUID.randomUUID(), UUID.randomUUID(), LogLevel.INFO, "   ", "svc", TIMESTAMP, RECEIVED_AT, null, null);
        assertThatThrownBy(() -> worker.consume(blankMessage))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(logDocumentRepository, never()).save(any());
        assertThat(meterRegistry.get(LogScopeMetrics.LOGS_FAILED_METRIC)
                .tag("stage", LogScopeMetrics.STAGE_WORKER).counter().count()).isEqualTo(3.0);
    }
}
