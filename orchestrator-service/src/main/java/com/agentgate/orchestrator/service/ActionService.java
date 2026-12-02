package com.agentgate.orchestrator.service;

import com.agentgate.orchestrator.dto.ActionResponse;
import com.agentgate.orchestrator.dto.CreateActionRequest;

import java.util.UUID;

public interface ActionService {

    ActionResponse start(CreateActionRequest request);

    ActionResponse get(UUID id);
}