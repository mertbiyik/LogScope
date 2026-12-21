package com.logscope.dto;

import java.util.List;

public record LogSearchResponse(
        List<LogEntryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
