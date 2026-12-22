package com.logscope.service;

import com.logscope.config.RabbitMqProperties;
import com.logscope.dto.BatchLogAcceptedResponse;
import com.logscope.dto.LogAcceptedResponse;
import com.logscope.dto.LogEvent;
import com.logscope.dto.LogIngestionRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class LogIngestionService {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqProperties rabbitMqProperties;
    private final Clock clock;
    private final LogScopeMetrics metrics;

    public LogIngestionService(
            RabbitTemplate rabbitTemplate,
            RabbitMqProperties rabbitMqProperties,
            Clock clock,
            LogScopeMetrics metrics) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitMqProperties = rabbitMqProperties;
        this.clock = clock;
        this.metrics = metrics;
    }

    public LogAcceptedResponse ingest(UUID projectId, LogIngestionRequest request) {
        Instant receivedAt = Instant.now(clock);
        LogEvent event = normalize(projectId, request, receivedAt);
        publish(event);
        metrics.recordLogsIngested(LogScopeMetrics.TYPE_SINGLE, 1);
        return new LogAcceptedResponse(1, event.eventId());
    }

    public BatchLogAcceptedResponse ingestBatch(UUID projectId, List<LogIngestionRequest> requests) {
        Instant receivedAt = Instant.now(clock);
        List<LogEvent> events = new ArrayList<>(requests.size());
        List<UUID> eventIds = new ArrayList<>(requests.size());

        for (LogIngestionRequest request : requests) {
            LogEvent event = normalize(projectId, request, receivedAt);
            events.add(event);
            eventIds.add(event.eventId());
        }

        for (LogEvent event : events) {
            publish(event);
        }

        metrics.recordLogsIngested(LogScopeMetrics.TYPE_BATCH, eventIds.size());
        return new BatchLogAcceptedResponse(eventIds.size(), List.copyOf(eventIds));
    }

    private void publish(LogEvent event) {
        try {
            rabbitTemplate.convertAndSend(
                    rabbitMqProperties.exchange(),
                    rabbitMqProperties.routingKey(),
                    event);
        } catch (RuntimeException ex) {
            metrics.recordLogFailed(LogScopeMetrics.STAGE_INGESTION);
            throw ex;
        }
    }

    private LogEvent normalize(UUID projectId, LogIngestionRequest request, Instant receivedAt) {
        Instant timestamp = request.timestamp() != null ? request.timestamp() : receivedAt;
        String service = request.service().trim();
        String traceId = (request.traceId() == null || request.traceId().isBlank())
                ? null
                : request.traceId().trim();
        Map<String, Object> metadata = (request.metadata() == null || request.metadata().isEmpty())
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<>(request.metadata()));

        return new LogEvent(
                UUID.randomUUID(),
                projectId,
                request.level(),
                request.message(),
                service,
                timestamp,
                receivedAt,
                traceId,
                metadata);
    }
}
