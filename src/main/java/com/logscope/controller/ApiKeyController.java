package com.logscope.controller;

import com.logscope.dto.ApiKeyCreatedResponse;
import com.logscope.dto.ApiKeyResponse;
import com.logscope.dto.CreateApiKeyRequest;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.ApiKeyService;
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
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiKeyCreatedResponse create(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateApiKeyRequest request) {
        return apiKeyService.create(currentUser.id(), projectId, request);
    }

    @GetMapping
    public List<ApiKeyResponse> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        return apiKeyService.list(currentUser.id(), projectId);
    }

    @DeleteMapping("/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @PathVariable UUID keyId) {
        apiKeyService.revoke(currentUser.id(), projectId, keyId);
    }
}
