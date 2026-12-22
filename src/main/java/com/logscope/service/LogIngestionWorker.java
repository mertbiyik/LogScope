package com.logscope.service;

import com.logscope.domain.LogDocument;
import com.logscope.dto.LogEvent;
import com.logscope.repository.LogDocumentRepository;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Service
public class LogIngestionWorker {

    private static final Logger log = LoggerFactory.getLogger(LogIngestionWorker.class);

    private final LogDocumentRepository logDocumentRepository;
    private final LogScopeMetrics metrics;

    public LogIngestionWorker(
            LogDocumentRepository logDocumentRepository,
            LogScopeMetrics metrics) {
        this.logDocumentRepository = logDocumentRepository;
        this.metrics = metrics;
    }

    @RabbitListener(queues = "${logscope.rabbitmq.queue}")
    public void consume(LogEvent event) {
        validatePayload(event);

        LogDocument document = toDocument(event);
        Timer.Sample sample = metrics.startWorkerIndexingTimer();
        try {
            logDocumentRepository.save(document);
            metrics.recordLogIndexed(event.level());
        } catch (RuntimeException ex) {
            metrics.recordLogFailed(LogScopeMetrics.STAGE_WORKER);
            log.error(
                    "Failed to index log event: eventId={}, projectId={}, level={}, service={}",
                    event.eventId(),
                    event.projectId(),
                    event.level(),
                    event.service(),
                    ex);
            throw ex;
        } finally {
            metrics.stopWorkerIndexingTimer(sample);
        }
    }

    LogDocument toDocument(LogEvent event) {
        return new LogDocument(
                event.eventId().toString(),
                event.projectId().toString(),
                event.level().name(),
                event.service(),
                event.message(),
                event.timestamp(),
                event.receivedAt(),
                event.traceId(),
                event.metadata());
    }

    private void validatePayload(LogEvent event) {
        if (event == null
                || event.eventId() == null
                || event.projectId() == null
                || event.level() == null
                || event.service() == null
                || event.service().isBlank()
                || event.message() == null
                || event.message().isBlank()
                || event.timestamp() == null) {
            metrics.recordLogFailed(LogScopeMetrics.STAGE_WORKER);
            log.warn(
                    "Rejecting invalid log event without requeue: eventId={}, projectId={}, level={}, service={}",
                    event != null ? event.eventId() : null,
                    event != null ? event.projectId() : null,
                    event != null ? event.level() : null,
                    event != null ? event.service() : null);
            throw new AmqpRejectAndDontRequeueException("Invalid log event payload");
        }
    }
}
