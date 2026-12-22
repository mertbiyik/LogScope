package com.logscope.controller;

import com.logscope.dto.LogSearchResponse;
import com.logscope.dto.LogStatsResponse;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.LogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/logs")
@Tag(name = "Log Search & Analytics", description = "JWT-secured full-text log search and aggregation endpoints")
public class LogQueryController {

    private final LogQueryService logQueryService;

    public LogQueryController(LogQueryService logQueryService) {
        this.logQueryService = logQueryService;
    }

    @GetMapping
    @Operation(summary = "Search project logs with full-text query, filters, and pagination")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Search results returned"),
        @ApiResponse(responseCode = "400", description = "Invalid query parameter or time range"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public LogSearchResponse search(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @RequestParam(name = "q", required = false) String queryText,
            @RequestParam(name = "level", required = false) String level,
            @RequestParam(name = "service", required = false) String service,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {
        return logQueryService.search(
                currentUser.id(),
                projectId,
                queryText,
                level,
                service,
                from,
                to,
                page,
                size,
                sortDir);
    }

    @GetMapping("/stats")
    @Operation(summary = "Aggregate project log statistics and time-series buckets")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Aggregated statistics returned"),
        @ApiResponse(responseCode = "400", description = "Invalid interval or time range"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public LogStatsResponse getStats(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to,
            @RequestParam(name = "interval", defaultValue = "1h") String interval) {
        return logQueryService.getStats(currentUser.id(), projectId, from, to, interval);
    }
}
