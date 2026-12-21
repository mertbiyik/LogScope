package com.logscope.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.logscope.domain.ApiKey;
import com.logscope.domain.Project;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.support.PostgresContainerSupport;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class RepositoryIntegrationTest extends PostgresContainerSupport {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ApiKeyRepository apiKeyRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void userFindByEmailAndUniqueConstraintWork() {
        User first = new User(UUID.randomUUID(), "repo-user@example.com", "hash1", "Repo User", Role.USER, NOW, NOW);
        userRepository.saveAndFlush(first);

        assertThat(userRepository.findByEmail("repo-user@example.com")).isPresent();

        User duplicate = new User(UUID.randomUUID(), "repo-user@example.com", "hash2", "Other", Role.USER, NOW, NOW);
        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void projectOwnershipQueriesAndApiKeyCascadeDeleteWork() {
        User ownerA = userRepository.saveAndFlush(
                new User(UUID.randomUUID(), "owner-a@example.com", "hash", "Owner A", Role.USER, NOW, NOW));
        User ownerB = userRepository.saveAndFlush(
                new User(UUID.randomUUID(), "owner-b@example.com", "hash", "Owner B", Role.USER, NOW, NOW));

        Project projectA = projectRepository.saveAndFlush(
                new Project(UUID.randomUUID(), ownerA.getId(), "Service A", "desc", NOW, NOW));
        Project projectB = projectRepository.saveAndFlush(
                new Project(UUID.randomUUID(), ownerB.getId(), "Service B", null, NOW, NOW));

        assertThat(projectRepository.findByIdAndOwnerId(projectA.getId(), ownerA.getId())).isPresent();
        assertThat(projectRepository.findByIdAndOwnerId(projectA.getId(), ownerB.getId())).isEmpty();

        List<Project> ownerAProjects = projectRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerA.getId());
        assertThat(ownerAProjects).extracting(Project::getId).containsExactly(projectA.getId());
        assertThat(ownerAProjects).extracting(Project::getId).doesNotContain(projectB.getId());

        String hash = "a".repeat(64);
        ApiKey apiKey = apiKeyRepository.saveAndFlush(
                new ApiKey(UUID.randomUUID(), projectA.getId(), "agent", "ls_123456789", hash, true, NOW));
        assertThat(apiKeyRepository.findByKeyHash(hash)).isPresent();

        projectRepository.delete(projectA);
        entityManager.flush();
        entityManager.clear();

        assertThat(apiKeyRepository.findById(apiKey.getId())).isEmpty();
    }
}
