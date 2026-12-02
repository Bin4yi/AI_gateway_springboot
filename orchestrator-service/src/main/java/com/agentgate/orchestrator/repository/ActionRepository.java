package com.agentgate.orchestrator.repository;

import com.agentgate.orchestrator.entity.Action;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ActionRepository extends JpaRepository<Action, UUID> {
}