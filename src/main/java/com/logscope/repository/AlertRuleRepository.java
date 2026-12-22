package com.logscope.repository;

import com.logscope.domain.AlertRule;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertRuleRepository extends JpaRepository<AlertRule, UUID> {

    List<AlertRule> findAllByProjectIdOrderByCreatedAtDesc(UUID projectId);

    Optional<AlertRule> findByIdAndProjectId(UUID id, UUID projectId);

    boolean existsByProjectIdAndName(UUID projectId, String name);

    List<AlertRule> findAllByEnabledTrue();
}
