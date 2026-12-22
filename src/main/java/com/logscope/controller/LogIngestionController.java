package com.logscope.controller;

import com.logscope.config.OpenApiConfig;
import com.logscope.dto.BatchLogAcceptedResponse;
import com.logscope.dto.LogAcceptedResponse;
import com.logscope.dto.LogIngestionRequest;
import com.logscope.security.ApiKeyPrincipal;
import com.logscope.service.LogIngestionService;
import com.logscope.service.RateLimitService;
import com.logscope.service.RateLimitService.RateLimitDecision;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/logs")
@SecurityRequirements(@SecurityRequirement(name = OpenApiConfig.API_KEY_AUTH_SCHEME))
public class LogIngestionController {

    private final LogIngestionService logIngestionService;
    private final RateLimitService rateLimitService;

    public LogIngestionController(
            LogIngestionService logIngestionService,
            RateLimitService rateLimitService) {
        this.logIngestionService = logIngestionService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping
    public ResponseEntity<LogAcceptedResponse> ingest(
            @AuthenticationPrincipal ApiKeyPrincipal principal,
            @Valid @RequestBody LogIngestionRequest request) {
        RateLimitDecision decision = rateLimitService.consume(principal.projectId(), 1L);
        LogAcceptedResponse response = logIngestionService.ingest(principal.projectId(), request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .header(RateLimitService.HEADER_LIMIT, String.valueOf(decision.limit()))
                .header(RateLimitService.HEADER_REMAINING, String.valueOf(decision.remaining()))
                .body(response);
    }

    @PostMapping("/batch")
    public ResponseEntity<BatchLogAcceptedResponse> ingestBatch(
            @AuthenticationPrincipal ApiKeyPrincipal principal,
            @RequestBody
            @NotEmpty(message = "Batch must contain between 1 and 100 log entries")
            @Size(min = 1, max = 100, message = "Batch must contain between 1 and 100 log entries")
            List<@NotNull(message = "Log entry must not be null") @Valid LogIngestionRequest> logs) {
        RateLimitDecision decision = rateLimitService.consume(principal.projectId(), logs.size());
        BatchLogAcceptedResponse response = logIngestionService.ingestBatch(principal.projectId(), logs);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .header(RateLimitService.HEADER_LIMIT, String.valueOf(decision.limit()))
                .header(RateLimitService.HEADER_REMAINING, String.valueOf(decision.remaining()))
                .body(response);
    }
}
