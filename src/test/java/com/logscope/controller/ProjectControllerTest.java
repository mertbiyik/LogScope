package com.logscope.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.config.ClockConfig;
import com.logscope.config.SecurityConfig;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.dto.CreateProjectRequest;
import com.logscope.dto.ProjectResponse;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.service.ProjectService;
import com.logscope.support.TestJwtPropertiesConfig;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProjectController.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    ErrorResponseFactory.class,
    GlobalExceptionHandler.class,
    ClockConfig.class,
    TestJwtPropertiesConfig.class
})
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=test-secret-test-secret-test-secret-123456",
    "logscope.security.jwt.expiration-ms=3600000"
})
class ProjectControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ProjectService projectService;

    @Test
    void projectsWithoutOrInvalidTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void createListGetAndDeleteProject() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);
        ProjectResponse project = new ProjectResponse(projectId, "Billing", "Billing logs", NOW, NOW);

        when(projectService.create(eq(userId), any(CreateProjectRequest.class))).thenReturn(project);
        when(projectService.list(userId)).thenReturn(List.of(project));
        when(projectService.get(userId, projectId)).thenReturn(project);

        mockMvc.perform(post("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Billing","description":"Billing logs"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(projectId.toString()))
                .andExpect(jsonPath("$.name").value("Billing"));

        mockMvc.perform(get("/api/v1/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(projectId.toString()));

        mockMvc.perform(get("/api/v1/projects/{projectId}", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Billing"));

        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        verify(projectService).delete(userId, projectId);
    }

    @Test
    void foreignProjectReturnsNotFound() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);
        when(projectService.get(userId, projectId))
                .thenThrow(new ResourceNotFoundException("Project not found"));

        mockMvc.perform(get("/api/v1/projects/{projectId}", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Project not found"));
    }

    @Test
    void invalidUuidPathVariableReturnsBadRequest() throws Exception {
        String token = tokenFor(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/projects/not-a-uuid")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'projectId'"));
    }

    private String tokenFor(UUID userId) {
        return jwtService.generateToken(new User(userId, "user@example.com", "hash", "User", Role.USER, NOW, NOW));
    }
}
