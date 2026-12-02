package com.agentgate.orchestrator.service;

import com.agentgate.orchestrator.dto.CreateActionRequest;
import com.agentgate.orchestrator.entity.Action;

import java.util.UUID;

public interface ActionStateService {

    Action create(CreateActionRequest request);

    Action markDenied(UUID id);

    Action markNoBudget(UUID id);

    Action markReserved(UUID id, UUID reservationId);

    Action markCompleted(UUID id, long actualCost);

    Action markFailed(UUID id, String reason);

    Action get(UUID id);
}