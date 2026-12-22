package com.logscope.service;

import com.logscope.domain.LogLevel;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class LogScopeMetrics {

    public static final String LOGS_INGESTED_METRIC = "logscope_logs_ingested_total";
    public static final String LOGS_INDEXED_METRIC = "logscope_logs_indexed_total";
    public static final String LOGS_FAILED_METRIC = "logscope_logs_failed_total";
    public static final String RATE_LIMIT_REJECTED_METRIC = "logscope_rate_limit_rejected_total";
    public static final String ALERTS_TRIGGERED_METRIC = "logscope_alerts_triggered_total";
    public static final String WORKER_INDEXING_DURATION_METRIC = "logscope_worker_indexing_duration";

    public static final String TYPE_SINGLE = "single";
    public static final String TYPE_BATCH = "batch";
    public static final String STAGE_INGESTION = "ingestion";
    public static final String STAGE_WORKER = "worker";

    private final MeterRegistry meterRegistry;
    private final Counter singleIngestedCounter;
    private final Counter batchIngestedCounter;
    private final Map<LogLevel, Counter> indexedByLevelCounters;
    private final Map<LogLevel, Counter> alertsTriggeredByLevelCounters;
    private final Counter ingestionFailedCounter;
    private final Counter workerFailedCounter;
    private final Counter rateLimitRejectedCounter;
    private final Timer workerIndexingTimer;

    public LogScopeMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;

        this.singleIngestedCounter = Counter.builder(LOGS_INGESTED_METRIC)
                .description("Total number of log events accepted by the ingestion API")
                .tag("type", TYPE_SINGLE)
                .register(meterRegistry);

        this.batchIngestedCounter = Counter.builder(LOGS_INGESTED_METRIC)
                .description("Total number of log events accepted by the ingestion API")
                .tag("type", TYPE_BATCH)
                .register(meterRegistry);

        this.indexedByLevelCounters = new EnumMap<>(LogLevel.class);
        this.alertsTriggeredByLevelCounters = new EnumMap<>(LogLevel.class);
        for (LogLevel level : LogLevel.values()) {
            Counter counter = Counter.builder(LOGS_INDEXED_METRIC)
                    .description("Total number of log documents indexed into Elasticsearch by the worker")
                    .tag("level", level.name())
                    .register(meterRegistry);
            this.indexedByLevelCounters.put(level, counter);

            Counter alertCounter = Counter.builder(ALERTS_TRIGGERED_METRIC)
                    .description("Total number of alert events triggered by the alerting engine")
                    .tag("level", level.name())
                    .register(meterRegistry);
            this.alertsTriggeredByLevelCounters.put(level, alertCounter);
        }

        this.ingestionFailedCounter = Counter.builder(LOGS_FAILED_METRIC)
                .description("Total number of log processing failures by pipeline stage")
                .tag("stage", STAGE_INGESTION)
                .register(meterRegistry);

        this.workerFailedCounter = Counter.builder(LOGS_FAILED_METRIC)
                .description("Total number of log processing failures by pipeline stage")
                .tag("stage", STAGE_WORKER)
                .register(meterRegistry);

        this.rateLimitRejectedCounter = Counter.builder(RATE_LIMIT_REJECTED_METRIC)
                .description("Total number of ingestion requests rejected due to rate limiting")
                .register(meterRegistry);

        this.workerIndexingTimer = Timer.builder(WORKER_INDEXING_DURATION_METRIC)
                .description("Time spent indexing a log document into Elasticsearch in the worker")
                .register(meterRegistry);
    }

    public void recordLogsIngested(String type, int count) {
        if (count <= 0) {
            return;
        }
        if (TYPE_BATCH.equals(type)) {
            batchIngestedCounter.increment(count);
        } else {
            singleIngestedCounter.increment(count);
        }
    }

    public void recordLogIndexed(LogLevel level) {
        if (level == null) {
            return;
        }
        Counter counter = indexedByLevelCounters.get(level);
        if (counter != null) {
            counter.increment();
        }
    }

    public void recordLogFailed(String stage) {
        if (STAGE_WORKER.equals(stage)) {
            workerFailedCounter.increment();
        } else {
            ingestionFailedCounter.increment();
        }
    }

    public void recordRateLimitRejected() {
        rateLimitRejectedCounter.increment();
    }

    public void recordAlertTriggered(LogLevel level) {
        if (level == null) {
            return;
        }
        Counter counter = alertsTriggeredByLevelCounters.get(level);
        if (counter != null) {
            counter.increment();
        }
    }

    public Timer.Sample startWorkerIndexingTimer() {
        return Timer.start(meterRegistry);
    }

    public void stopWorkerIndexingTimer(Timer.Sample sample) {
        if (sample != null) {
            sample.stop(workerIndexingTimer);
        }
    }
}
