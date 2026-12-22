package com.logscope.repository;

import com.logscope.domain.AlertEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertEventRepository extends JpaRepository<AlertEvent, UUID> {

    List<AlertEvent> findTop50ByProjectIdOrderByTriggeredAtDesc(UUID projectId);
}
