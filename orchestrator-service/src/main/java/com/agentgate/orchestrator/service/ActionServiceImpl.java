package com.agentgate.orchestrator.service;

import com.agentgate.orchestrator.client.BudgetClient;
import com.agentgate.orchestrator.client.PolicyClient;
import com.agentgate.orchestrator.client.dto.ReserveResponse;
import com.agentgate.orchestrator.dto.ActionResponse;
import com.agentgate.orchestrator.dto.CreateActionRequest;
import com.agentgate.orchestrator.entity.Action;
import com.agentgate.orchestrator.tool.ToolFailedException;
import com.agentgate.orchestrator.tool.ToolResult;
import com.agentgate.orchestrator.tool.ToolRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class ActionServiceImpl implements ActionService {

    private static final Logger log = LoggerFactory.getLogger(ActionServiceImpl.class);

    private final ActionStateService stateService;
    private final PolicyClient policyClient;
    private final BudgetClient budgetClient;
    private final ToolRunner toolRunner;

    public ActionServiceImpl(
            ActionStateService stateService,
            PolicyClient policyClient,
            BudgetClient budgetClient,
            ToolRunner toolRunner
    ) {
        this.stateService = stateService;
        this.policyClient = policyClient;
        this.budgetClient = budgetClient;
        this.toolRunner = toolRunner;
    }

    @Override
    public ActionResponse start(CreateActionRequest request) {
        Action action = stateService.create(request);
        UUID id = action.getId();

        boolean allowed = policyClient.isAllowed(
                action.getTenantId(),
                action.getAgentId(),
                action.getTool()
        );
        if (!allowed) {
            return toResponse(stateService.markDenied(id));
        }

        Optional<ReserveResponse> reservation = budgetClient.reserve(
                action.getTenantId(),
                id.toString(),
                action.getEstimatedCost()
        );
        if (reservation.isEmpty()) {
            return toResponse(stateService.markNoBudget(id));
        }

        stateService.markReserved(id, reservation.get().reservationId());

        try {
            ToolResult result = toolRunner.run(action);
            long realCost = result.realCost();
            long actual = Math.min(realCost, action.getEstimatedCost());
            if (realCost > action.getEstimatedCost()) {
                log.warn("Action {} realCost {} exceeded estimate {}; capped to {}",
                        id, realCost, action.getEstimatedCost(), actual);
            }
            return toResponse(stateService.markCompleted(id, actual));
        } catch (ToolFailedException e) {
            return toResponse(stateService.markFailed(id, e.getMessage()));
        }
    }

    @Override
    public ActionResponse get(UUID id) {
        return toResponse(stateService.get(id));
    }

    private ActionResponse toResponse(Action a) {
        return new ActionResponse(
                a.getId(),
                a.getTenantId(),
                a.getAgentId(),
                a.getTool(),
                a.getStatus().name(),
                a.getActualCost(),
                a.getFailureReason(),
                a.getCreatedAt()
        );
    }
}