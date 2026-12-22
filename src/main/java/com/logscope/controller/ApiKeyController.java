package com.logscope.controller;

import com.logscope.dto.ApiKeyCreatedResponse;
import com.logscope.dto.ApiKeyResponse;
import com.logscope.dto.CreateApiKeyRequest;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.ApiKeyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/api-keys")
@Tag(name = "API Keys", description = "Project API key creation, listing, and revocation")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new API key (plaintext key is returned only once)")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "API key created"),
        @ApiResponse(responseCode = "400", description = "Validation error or invalid project UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ApiKeyCreatedResponse create(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateApiKeyRequest request) {
        return apiKeyService.create(currentUser.id(), projectId, request);
    }

    @GetMapping
    @Operation(summary = "List API keys for a project without exposing secrets or hashes")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "API keys listed"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public List<ApiKeyResponse> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        return apiKeyService.list(currentUser.id(), projectId);
    }

    @DeleteMapping("/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke (soft-disable) an API key idempotently")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "API key revoked"),
        @ApiResponse(responseCode = "400", description = "Invalid project or key UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project or API key not found")
    })
    public void revoke(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @PathVariable UUID keyId) {
        apiKeyService.revoke(currentUser.id(), projectId, keyId);
    }
}
