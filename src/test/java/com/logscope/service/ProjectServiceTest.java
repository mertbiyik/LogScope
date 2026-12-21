package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.Project;
import com.logscope.dto.CreateProjectRequest;
import com.logscope.dto.ProjectResponse;
import com.logscope.exception.ProjectNameAlreadyExistsException;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.ProjectRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ProjectRepository projectRepository;

    private ProjectService projectService;

    @BeforeEach
    void setUp() {
        projectService = new ProjectService(projectRepository, Clock.fixed(FIXED_TIME, ZoneOffset.UTC));
    }

    @Test
    void createSavesProjectForOwner() {
        UUID ownerId = UUID.randomUUID();
        when(projectRepository.existsByOwnerIdAndName(ownerId, "Payments")).thenReturn(false);
        when(projectRepository.saveAndFlush(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectResponse response = projectService.create(ownerId, new CreateProjectRequest("  Payments  ", " desc "));

        assertThat(response.name()).isEqualTo("Payments");
        assertThat(response.description()).isEqualTo("desc");
        assertThat(response.createdAt()).isEqualTo(FIXED_TIME);
    }

    @Test
    void createDuplicateNameThrowsConflict() {
        UUID ownerId = UUID.randomUUID();
        when(projectRepository.existsByOwnerIdAndName(ownerId, "Payments")).thenReturn(true);

        assertThatThrownBy(() -> projectService.create(ownerId, new CreateProjectRequest("Payments", null)))
                .isInstanceOf(ProjectNameAlreadyExistsException.class);
    }

    @Test
    void getOrDeleteAnotherOwnersProjectThrowsNotFound() {
        UUID otherOwner = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectRepository.findByIdAndOwnerId(projectId, otherOwner)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.get(otherOwner, projectId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> projectService.delete(otherOwner, projectId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteRemovesOwnedProject() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Project project = new Project(projectId, ownerId, "Payments", null, FIXED_TIME, FIXED_TIME);
        when(projectRepository.findByIdAndOwnerId(projectId, ownerId)).thenReturn(Optional.of(project));

        projectService.delete(ownerId, projectId);

        verify(projectRepository).delete(project);
    }
}
