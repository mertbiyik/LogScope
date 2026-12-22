package com.logscope.controller;

import com.logscope.dto.CreateProjectRequest;
import com.logscope.dto.ProjectResponse;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.ProjectService;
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
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects", description = "Tenant-isolated project management endpoints")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new project for the authenticated user")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Project created"),
        @ApiResponse(responseCode = "400", description = "Validation error or malformed request body"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "409", description = "Project name already exists for this user")
    })
    public ProjectResponse create(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateProjectRequest request) {
        return projectService.create(currentUser.id(), request);
    }

    @GetMapping
    @Operation(summary = "List projects owned by the authenticated user")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Projects listed"),
        @ApiResponse(responseCode = "401", description = "Authentication required")
    })
    public List<ProjectResponse> list(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return projectService.list(currentUser.id());
    }

    @GetMapping("/{projectId}")
    @Operation(summary = "Get a single project owned by the authenticated user")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Project retrieved"),
        @ApiResponse(responseCode = "400", description = "Invalid project UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ProjectResponse get(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        return projectService.get(currentUser.id(), projectId);
    }

    @DeleteMapping("/{projectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a project and its associated API keys")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Project deleted"),
        @ApiResponse(responseCode = "400", description = "Invalid project UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public void delete(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        projectService.delete(currentUser.id(), projectId);
    }
}
