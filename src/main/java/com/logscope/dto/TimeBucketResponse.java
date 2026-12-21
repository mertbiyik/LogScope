package com.logscope.dto;

import java.time.Instant;

public record TimeBucketResponse(Instant timestamp, long count) {
}
