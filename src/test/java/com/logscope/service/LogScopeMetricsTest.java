package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.logscope.domain.LogLevel;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LogScopeMetricsTest {

    private static final Set<String> ALLOWED_TAG_KEYS = Set.of("application", "type", "level", "stage");

    @Test
    void recordsCustomMetricsInPrometheusFormatWithStrictlyBoundedLowCardinalityTags() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        registry.config().commonTags("application", "logscope");

        LogScopeMetrics metrics = new LogScopeMetrics(registry);

        metrics.recordLogsIngested(LogScopeMetrics.TYPE_SINGLE, 2);
        metrics.recordLogsIngested(LogScopeMetrics.TYPE_BATCH, 3);
        metrics.recordLogIndexed(LogLevel.ERROR);
        metrics.recordLogIndexed(LogLevel.ERROR);
        metrics.recordLogIndexed(LogLevel.INFO);
        metrics.recordLogFailed(LogScopeMetrics.STAGE_INGESTION);
        metrics.recordLogFailed(LogScopeMetrics.STAGE_WORKER);
        metrics.recordRateLimitRejected();
        metrics.recordAlertTriggered(LogLevel.ERROR);

        Timer.Sample sample = metrics.startWorkerIndexingTimer();
        metrics.stopWorkerIndexingTimer(sample);

        // Verify strictly bounded tag keys across all registered custom meters
        for (Meter meter : registry.getMeters()) {
            Set<String> tagKeys = meter.getId().getTags().stream()
                    .map(Tag::getKey)
                    .collect(Collectors.toSet());
            assertThat(tagKeys).isSubsetOf(ALLOWED_TAG_KEYS);
        }

        String scrape = registry.scrape();
        assertThat(scrape).contains("logscope_logs_ingested_total{application=\"logscope\",type=\"single\"} 2.0");
        assertThat(scrape).contains("logscope_logs_ingested_total{application=\"logscope\",type=\"batch\"} 3.0");
        assertThat(scrape).contains("logscope_logs_indexed_total{application=\"logscope\",level=\"ERROR\"} 2.0");
        assertThat(scrape).contains("logscope_logs_indexed_total{application=\"logscope\",level=\"INFO\"} 1.0");
        assertThat(scrape).contains("logscope_logs_failed_total{application=\"logscope\",stage=\"ingestion\"} 1.0");
        assertThat(scrape).contains("logscope_logs_failed_total{application=\"logscope\",stage=\"worker\"} 1.0");
        assertThat(scrape).contains("logscope_rate_limit_rejected_total{application=\"logscope\"} 1.0");
        assertThat(scrape).contains("logscope_alerts_triggered_total{application=\"logscope\",level=\"ERROR\"} 1.0");
        assertThat(scrape).contains("logscope_worker_indexing_duration_seconds_count{application=\"logscope\"} 1");
    }
}
