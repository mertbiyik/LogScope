package com.logscope.service;

import com.logscope.domain.Project;
import com.logscope.dto.CreateProjectRequest;
import com.logscope.dto.ProjectResponse;
import com.logscope.exception.ProjectNameAlreadyExistsException;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.ProjectRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private static final String PROJECT_NOT_FOUND_MESSAGE = "Project not found";
    private static final String PROJECT_NAME_EXISTS_MESSAGE = "A project with this name already exists";

    private final ProjectRepository projectRepository;
    private final Clock clock;

    public ProjectService(ProjectRepository projectRepository, Clock clock) {
        this.projectRepository = projectRepository;
        this.clock = clock;
    }

    @Transactional
    public ProjectResponse create(UUID ownerId, CreateProjectRequest request) {
        String name = request.name().trim();
        if (projectRepository.existsByOwnerIdAndName(ownerId, name)) {
            throw new ProjectNameAlreadyExistsException(PROJECT_NAME_EXISTS_MESSAGE);
        }

        Instant now = Instant.now(clock);
        String description = request.description() == null ? null : request.description().trim();
        Project project = new Project(
                UUID.randomUUID(),
                ownerId,
                name,
                description,
                now,
                now);

        try {
            project = projectRepository.saveAndFlush(project);
        } catch (DataIntegrityViolationException ex) {
            throw new ProjectNameAlreadyExistsException(PROJECT_NAME_EXISTS_MESSAGE);
        }

        return toResponse(project);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> list(UUID ownerId) {
        return projectRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(UUID ownerId, UUID projectId) {
        return toResponse(requireOwnedProject(ownerId, projectId));
    }

    @Transactional
    public void delete(UUID ownerId, UUID projectId) {
        Project project = requireOwnedProject(ownerId, projectId);
        projectRepository.delete(project);
    }

    @Transactional(readOnly = true)
    public Project requireOwnedProject(UUID ownerId, UUID projectId) {
        return projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException(PROJECT_NOT_FOUND_MESSAGE));
    }

    private ProjectResponse toResponse(Project project) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getCreatedAt(),
                project.getUpdatedAt());
    }
}
