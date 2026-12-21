package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.Buckets;
import co.elastic.clients.elasticsearch._types.aggregations.DateHistogramAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.DateHistogramBucket;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsBucket;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import com.logscope.domain.LogDocument;
import com.logscope.domain.LogLevel;
import com.logscope.domain.Project;
import com.logscope.dto.LogSearchResponse;
import com.logscope.dto.LogStatsResponse;
import com.logscope.exception.InvalidQueryParameterException;
import com.logscope.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchAggregations;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;

@ExtendWith(MockitoExtension.class)
class LogQueryServiceTest {

    private static final Instant T1 = Instant.parse("2026-12-21T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-21T12:00:00Z");

    @Mock
    private ProjectService projectService;

    @Mock
    private ElasticsearchOperations elasticsearchOperations;

    private LogQueryService logQueryService;

    @BeforeEach
    void setUp() {
        logQueryService = new LogQueryService(projectService, elasticsearchOperations);
    }

    @Test
    void searchEnforcesProjectOwnershipBeforeQueryingElasticsearch() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Project not found"))
                .when(projectService).requireOwnedProject(ownerId, projectId);

        assertThatThrownBy(() -> logQueryService.search(
                ownerId, projectId, null, null, null, null, null, 0, 20, "desc"))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(elasticsearchOperations, never()).search(any(NativeQuery.class), eq(LogDocument.class));
    }

    @Test
    void searchRejectsInvalidTimeRangePaginationSortAndLevel() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "App", null, T1, T1));

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, null, null, T2, T1, 0, 20, "desc"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("'from'");

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, null, null, null, null, -1, 20, "desc"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("'page'");

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, null, null, null, null, 0, 0, "desc"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("'size'");

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, null, null, null, null, 0, 101, "desc"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("'size'");

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, null, null, null, null, 0, 20, "random"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("'sortDir'");

        assertThatThrownBy(() -> logQueryService.search(ownerId, projectId, null, "CRITICAL", null, null, null, 0, 20, "desc"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("Unsupported log level");
    }

    @Test
    void searchBuildsBoolFilterAndMustQueryAndMapsPaginatedResponse() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "App", null, T1, T1));

        LogDocument doc = new LogDocument(
                eventId.toString(),
                projectId.toString(),
                "ERROR",
                "billing-api",
                "Payment timeout",
                T1,
                T2,
                "tr-1",
                Map.of("orderId", 99));
        SearchHit<LogDocument> hit = new SearchHit<>(
                LogDocument.INDEX_NAME, doc.getId(), null, 1.0f, null, null, null, null, null, null, doc);
        @SuppressWarnings("unchecked")
        SearchHits<LogDocument> searchHits = mock(SearchHits.class);
        when(searchHits.getSearchHits()).thenReturn(List.of(hit));
        when(searchHits.getTotalHits()).thenReturn(25L);

        when(elasticsearchOperations.search(any(NativeQuery.class), eq(LogDocument.class)))
                .thenReturn(searchHits);

        LogSearchResponse response = logQueryService.search(
                ownerId, projectId, "timeout", "error", "billing-api", T1, T2, 1, 10, "asc");

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(10);
        assertThat(response.totalElements()).isEqualTo(25L);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).eventId()).isEqualTo(eventId);
        assertThat(response.items().get(0).level()).isEqualTo(LogLevel.ERROR);
        assertThat(response.items().get(0).metadata()).containsEntry("orderId", 99);

        ArgumentCaptor<NativeQuery> queryCaptor = ArgumentCaptor.forClass(NativeQuery.class);
        verify(elasticsearchOperations).search(queryCaptor.capture(), eq(LogDocument.class));

        NativeQuery captured = queryCaptor.getValue();
        assertThat(captured.getTrackTotalHits()).isTrue();
        assertThat(captured.getPageable().getPageNumber()).isEqualTo(1);
        assertThat(captured.getPageable().getPageSize()).isEqualTo(10);
        assertThat(captured.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "timestamp"));
        assertThat(captured.getQuery()).isNotNull();
        assertThat(captured.getQuery().isBool()).isTrue();

        BoolQuery boolQuery = captured.getQuery().bool();
        assertThat(boolQuery.filter()).hasSize(4);
        assertThat(boolQuery.must()).hasSize(1);
    }

    @Test
    void getStatsValidatesIntervalAllowlistAndTimeRange() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "App", null, T1, T1));

        assertThatThrownBy(() -> logQueryService.getStats(ownerId, projectId, T2, T1, "1h"))
                .isInstanceOf(InvalidQueryParameterException.class);

        assertThatThrownBy(() -> logQueryService.getStats(ownerId, projectId, null, null, "2w"))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("Unsupported interval");
    }

    @Test
    void getStatsMapsAggregationsAndCalculatesErrorRate() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "App", null, T1, T1));

        Aggregate byLevelAgg = Aggregate.of(a -> a.sterms(StringTermsAggregate.of(st -> st
                .sumOtherDocCount(0L)
                .docCountErrorUpperBound(0L)
                .buckets(Buckets.of(b -> b.array(List.of(
                        StringTermsBucket.of(tb -> tb.key(FieldValue.of("INFO")).docCount(6L)),
                        StringTermsBucket.of(tb -> tb.key(FieldValue.of("ERROR")).docCount(3L)),
                        StringTermsBucket.of(tb -> tb.key(FieldValue.of("FATAL")).docCount(1L)))))))));

        Aggregate byServiceAgg = Aggregate.of(a -> a.sterms(StringTermsAggregate.of(st -> st
                .sumOtherDocCount(0L)
                .docCountErrorUpperBound(0L)
                .buckets(Buckets.of(b -> b.array(List.of(
                        StringTermsBucket.of(tb -> tb.key(FieldValue.of("billing-api")).docCount(7L)),
                        StringTermsBucket.of(tb -> tb.key(FieldValue.of("auth-api")).docCount(3L)))))))));

        Aggregate overTimeAgg = Aggregate.of(a -> a.dateHistogram(DateHistogramAggregate.of(dh -> dh
                .buckets(Buckets.of(b -> b.array(List.of(
                        DateHistogramBucket.of(hb -> hb.key(T1.toEpochMilli()).docCount(10L)))))))));

        ElasticsearchAggregations esAggregations = new ElasticsearchAggregations(Map.of(
                "by_level", byLevelAgg,
                "by_service", byServiceAgg,
                "over_time", overTimeAgg));

        @SuppressWarnings("unchecked")
        SearchHits<LogDocument> hits = mock(SearchHits.class);
        when(hits.getTotalHits()).thenReturn(10L);
        org.mockito.Mockito.doReturn(esAggregations).when(hits).getAggregations();
        when(elasticsearchOperations.search(any(NativeQuery.class), eq(LogDocument.class))).thenReturn(hits);

        LogStatsResponse stats = logQueryService.getStats(ownerId, projectId, T1, T2, "15m");

        assertThat(stats.totalCount()).isEqualTo(10L);
        assertThat(stats.errorCount()).isEqualTo(4L);
        assertThat(stats.errorRate()).isEqualTo(0.4);
        assertThat(stats.byLevel()).containsEntry("INFO", 6L).containsEntry("ERROR", 3L).containsEntry("FATAL", 1L);
        assertThat(stats.byService()).containsEntry("billing-api", 7L).containsEntry("auth-api", 3L);
        assertThat(stats.buckets()).hasSize(1);
        assertThat(stats.buckets().get(0).timestamp()).isEqualTo(T1);
        assertThat(stats.buckets().get(0).count()).isEqualTo(10L);
    }
}
