package com.logscope.dto;

import java.util.List;
import java.util.Map;

public record LogStatsResponse(
        long totalCount,
        long errorCount,
        double errorRate,
        Map<String, Long> byLevel,
        Map<String, Long> byService,
        List<TimeBucketResponse> buckets) {
}
