package com.logscope.service;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.aggregations.DateHistogramBucket;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsBucket;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.logscope.domain.LogDocument;
import com.logscope.domain.LogLevel;
import com.logscope.dto.LogEntryResponse;
import com.logscope.dto.LogSearchResponse;
import com.logscope.dto.LogStatsResponse;
import com.logscope.dto.TimeBucketResponse;
import com.logscope.exception.InvalidQueryParameterException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchAggregation;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchAggregations;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.AggregationsContainer;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.stereotype.Service;

@Service
public class LogQueryService {

    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String DEFAULT_SORT_DIR = "desc";
    private static final String DEFAULT_INTERVAL = "1h";
    private static final Set<String> ALLOWED_INTERVALS =
            Set.of("1m", "5m", "15m", "30m", "1h", "6h", "12h", "1d");

    private static final String AGG_BY_LEVEL = "by_level";
    private static final String AGG_BY_SERVICE = "by_service";
    private static final String AGG_OVER_TIME = "over_time";

    private final ProjectService projectService;
    private final ElasticsearchOperations elasticsearchOperations;

    public LogQueryService(
            ProjectService projectService,
            ElasticsearchOperations elasticsearchOperations) {
        this.projectService = projectService;
        this.elasticsearchOperations = elasticsearchOperations;
    }

    public LogSearchResponse search(
            UUID ownerId,
            UUID projectId,
            String queryText,
            String level,
            String service,
            Instant from,
            Instant to,
            int page,
            int size,
            String sortDir) {
        projectService.requireOwnedProject(ownerId, projectId);

        validateTimeRange(from, to);
        validatePagination(page, size);
        Sort.Direction direction = parseSortDirection(sortDir);
        LogLevel normalizedLevel = parseOptionalLevel(level);

        BoolQuery.Builder boolBuilder = new BoolQuery.Builder();
        boolBuilder.filter(termQuery("projectId", projectId.toString()));

        if (normalizedLevel != null) {
            boolBuilder.filter(termQuery("level", normalizedLevel.name()));
        }
        if (service != null && !service.isBlank()) {
            boolBuilder.filter(termQuery("service", service.trim()));
        }
        if (from != null || to != null) {
            boolBuilder.filter(timestampRangeQuery(from, to));
        }
        if (queryText != null && !queryText.isBlank()) {
            String trimmedQuery = queryText.trim();
            boolBuilder.must(Query.of(q -> q.match(m -> m.field("message").query(trimmedQuery))));
        }

        NativeQuery searchQuery = NativeQuery.builder()
                .withQuery(Query.of(q -> q.bool(boolBuilder.build())))
                .withPageable(PageRequest.of(page, size, Sort.by(direction, "timestamp")))
                .withTrackTotalHits(true)
                .build();

        SearchHits<LogDocument> hits = elasticsearchOperations.search(searchQuery, LogDocument.class);
        List<LogEntryResponse> items = hits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .map(this::toEntryResponse)
                .toList();

        long totalElements = hits.getTotalHits();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);

        return new LogSearchResponse(items, page, size, totalElements, totalPages);
    }

    public LogStatsResponse getStats(
            UUID ownerId,
            UUID projectId,
            Instant from,
            Instant to,
            String interval) {
        projectService.requireOwnedProject(ownerId, projectId);

        validateTimeRange(from, to);
        String normalizedInterval = parseInterval(interval);

        BoolQuery.Builder boolBuilder = new BoolQuery.Builder();
        boolBuilder.filter(termQuery("projectId", projectId.toString()));
        if (from != null || to != null) {
            boolBuilder.filter(timestampRangeQuery(from, to));
        }

        NativeQuery statsQuery = NativeQuery.builder()
                .withQuery(Query.of(q -> q.bool(boolBuilder.build())))
                .withMaxResults(0)
                .withTrackTotalHits(true)
                .withAggregation(AGG_BY_LEVEL, Aggregation.of(a -> a.terms(t -> t.field("level").size(10))))
                .withAggregation(AGG_BY_SERVICE, Aggregation.of(a -> a.terms(t -> t.field("service").size(50))))
                .withAggregation(
                        AGG_OVER_TIME,
                        Aggregation.of(a -> a.dateHistogram(
                                dh -> dh.field("timestamp").fixedInterval(fi -> fi.time(normalizedInterval)))))
                .build();

        SearchHits<LogDocument> hits = elasticsearchOperations.search(statsQuery, LogDocument.class);
        long totalCount = hits.getTotalHits();

        Map<String, Long> byLevel = new LinkedHashMap<>();
        Map<String, Long> byService = new LinkedHashMap<>();
        List<TimeBucketResponse> buckets = new ArrayList<>();

        AggregationsContainer<?> container = hits.getAggregations();
        if (container instanceof ElasticsearchAggregations esAggregations) {
            extractTermsBuckets(esAggregations.get(AGG_BY_LEVEL), byLevel);
            extractTermsBuckets(esAggregations.get(AGG_BY_SERVICE), byService);
            extractDateHistogramBuckets(esAggregations.get(AGG_OVER_TIME), buckets);
        }

        long errorCount = byLevel.getOrDefault(LogLevel.ERROR.name(), 0L)
                + byLevel.getOrDefault(LogLevel.FATAL.name(), 0L);
        double errorRate = totalCount == 0 ? 0.0 : (double) errorCount / totalCount;

        return new LogStatsResponse(totalCount, errorCount, errorRate, byLevel, byService, buckets);
    }

    private void extractTermsBuckets(ElasticsearchAggregation wrapper, Map<String, Long> target) {
        if (wrapper == null || wrapper.aggregation() == null || wrapper.aggregation().getAggregate() == null) {
            return;
        }
        if (wrapper.aggregation().getAggregate().isSterms()) {
            for (StringTermsBucket bucket : wrapper.aggregation().getAggregate().sterms().buckets().array()) {
                target.put(bucket.key().stringValue(), bucket.docCount());
            }
        }
    }

    private void extractDateHistogramBuckets(
            ElasticsearchAggregation wrapper,
            List<TimeBucketResponse> target) {
        if (wrapper == null || wrapper.aggregation() == null || wrapper.aggregation().getAggregate() == null) {
            return;
        }
        if (wrapper.aggregation().getAggregate().isDateHistogram()) {
            for (DateHistogramBucket bucket : wrapper.aggregation().getAggregate().dateHistogram().buckets().array()) {
                target.add(new TimeBucketResponse(Instant.ofEpochMilli(bucket.key()), bucket.docCount()));
            }
        }
    }

    private Query termQuery(String field, String value) {
        return Query.of(q -> q.term(t -> t.field(field).value(value)));
    }

    private Query timestampRangeQuery(Instant from, Instant to) {
        return Query.of(q -> q.range(r -> r.date(d -> {
            d.field("timestamp");
            if (from != null) {
                d.gte(from.toString());
            }
            if (to != null) {
                d.lte(to.toString());
            }
            return d;
        })));
    }

    private void validateTimeRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidQueryParameterException("Parameter 'from' must be before or equal to 'to'");
        }
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new InvalidQueryParameterException("Parameter 'page' must be greater than or equal to 0");
        }
        if (size < MIN_PAGE_SIZE || size > MAX_PAGE_SIZE) {
            throw new InvalidQueryParameterException("Parameter 'size' must be between 1 and 100");
        }
    }

    private Sort.Direction parseSortDirection(String sortDir) {
        String normalized = (sortDir == null || sortDir.isBlank())
                ? DEFAULT_SORT_DIR
                : sortDir.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "desc" -> Sort.Direction.DESC;
            case "asc" -> Sort.Direction.ASC;
            default -> throw new InvalidQueryParameterException("Parameter 'sortDir' must be 'asc' or 'desc'");
        };
    }

    private LogLevel parseOptionalLevel(String level) {
        if (level == null || level.isBlank()) {
            return null;
        }
        String normalized = level.trim().toUpperCase(Locale.ROOT);
        try {
            return LogLevel.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new InvalidQueryParameterException("Unsupported log level: '" + level + "'");
        }
    }

    private String parseInterval(String interval) {
        String normalized = (interval == null || interval.isBlank())
                ? DEFAULT_INTERVAL
                : interval.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_INTERVALS.contains(normalized)) {
            throw new InvalidQueryParameterException(
                    "Unsupported interval '" + interval + "'. Allowed values: 1m, 5m, 15m, 30m, 1h, 6h, 12h, 1d");
        }
        return normalized;
    }

    private LogEntryResponse toEntryResponse(LogDocument doc) {
        return new LogEntryResponse(
                UUID.fromString(doc.getId()),
                UUID.fromString(doc.getProjectId()),
                LogLevel.valueOf(doc.getLevel()),
                doc.getMessage(),
                doc.getService(),
                doc.getTimestamp(),
                doc.getReceivedAt(),
                doc.getTraceId(),
                doc.getMetadata());
    }
}
