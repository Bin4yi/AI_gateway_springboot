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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActionServiceImplTest {

    @Mock
    private ActionStateService stateService;

    @Mock
    private PolicyClient policyClient;

    @Mock
    private BudgetClient budgetClient;

    @Mock
    private ToolRunner toolRunner;

    @InjectMocks
    private ActionServiceImpl actionService;

    @Test
    void start_policyDenies_marksDenied() {
        CreateActionRequest req = new CreateActionRequest("e2e", "bot", "delete_data", 50L, Map.of());
        Action started = new Action("e2e", "bot", "delete_data", 50L, Map.of());
        Action denied = new Action("e2e", "bot", "delete_data", 50L, Map.of());
        denied.markDenied();

        when(stateService.create(req)).thenReturn(started);
        when(policyClient.isAllowed("e2e", "bot", "delete_data")).thenReturn(false);
        when(stateService.markDenied(started.getId())).thenReturn(denied);

        ActionResponse response = actionService.start(req);

        assertThat(response.status()).isEqualTo("DENIED");
        verify(stateService).markDenied(started.getId());
        verifyNoInteractions(budgetClient, toolRunner);
    }

    @Test
    void start_noBudget_marksNoBudget() {
        CreateActionRequest req = new CreateActionRequest("e2e", "bot", "send_email", 50L, Map.of());
        Action started = new Action("e2e", "bot", "send_email", 50L, Map.of());
        Action noBudget = new Action("e2e", "bot", "send_email", 50L, Map.of());
        noBudget.markNoBudget();

        when(stateService.create(req)).thenReturn(started);
        when(policyClient.isAllowed("e2e", "bot", "send_email")).thenReturn(true);
        when(budgetClient.reserve("e2e", started.getId().toString(), 50L)).thenReturn(Optional.empty());
        when(stateService.markNoBudget(started.getId())).thenReturn(noBudget);

        ActionResponse response = actionService.start(req);

        assertThat(response.status()).isEqualTo("NO_BUDGET");
        verify(stateService).markNoBudget(started.getId());
        verifyNoInteractions(toolRunner);
    }

    @Test
    void start_toolFails_marksFailed() {
        CreateActionRequest req = new CreateActionRequest("e2e", "bot", "send_email", 50L, Map.of());
        Action started = new Action("e2e", "bot", "send_email", 50L, Map.of());
        Action failed = new Action("e2e", "bot", "send_email", 50L, Map.of());
        failed.markFailed("HTTP 500");
        UUID resId = UUID.randomUUID();
        ReserveResponse reserveResp = new ReserveResponse(resId, "e2e", started.getId().toString(), 50L, "HELD", Instant.now());

        when(stateService.create(req)).thenReturn(started);
        when(policyClient.isAllowed("e2e", "bot", "send_email")).thenReturn(true);
        when(budgetClient.reserve("e2e", started.getId().toString(), 50L)).thenReturn(Optional.of(reserveResp));
        when(toolRunner.run(started)).thenThrow(new ToolFailedException("HTTP 500"));
        when(stateService.markFailed(started.getId(), "HTTP 500")).thenReturn(failed);

        ActionResponse response = actionService.start(req);

        assertThat(response.status()).isEqualTo("FAILED");
        assertThat(response.failureReason()).isEqualTo("HTTP 500");
        verify(stateService).markReserved(started.getId(), resId);
        verify(stateService).markFailed(started.getId(), "HTTP 500");
    }

    @Test
    void start_happyPath_completes() {
        CreateActionRequest req = new CreateActionRequest("e2e", "bot", "send_email", 50L, Map.of());
        Action started = new Action("e2e", "bot", "send_email", 50L, Map.of());
        Action completed = new Action("e2e", "bot", "send_email", 50L, Map.of());
        completed.markCompleted(32L);
        UUID resId = UUID.randomUUID();
        ReserveResponse reserveResp = new ReserveResponse(resId, "e2e", started.getId().toString(), 50L, "HELD", Instant.now());

        when(stateService.create(req)).thenReturn(started);
        when(policyClient.isAllowed("e2e", "bot", "send_email")).thenReturn(true);
        when(budgetClient.reserve("e2e", started.getId().toString(), 50L)).thenReturn(Optional.of(reserveResp));
        when(toolRunner.run(started)).thenReturn(new ToolResult(32L));
        when(stateService.markCompleted(started.getId(), 32L)).thenReturn(completed);

        ActionResponse response = actionService.start(req);

        assertThat(response.status()).isEqualTo("COMPLETED");
        assertThat(response.actualCost()).isEqualTo(32L);
        verify(stateService).markCompleted(started.getId(), 32L);
    }

    @Test
    void start_costAboveEstimate_capped() {
        CreateActionRequest req = new CreateActionRequest("e2e", "bot", "send_email", 50L, Map.of());
        Action started = new Action("e2e", "bot", "send_email", 50L, Map.of());
        Action completed = new Action("e2e", "bot", "send_email", 50L, Map.of());
        completed.markCompleted(50L);
        UUID resId = UUID.randomUUID();
        ReserveResponse reserveResp = new ReserveResponse(resId, "e2e", started.getId().toString(), 50L, "HELD", Instant.now());

        when(stateService.create(req)).thenReturn(started);
        when(policyClient.isAllowed("e2e", "bot", "send_email")).thenReturn(true);
        when(budgetClient.reserve("e2e", started.getId().toString(), 50L)).thenReturn(Optional.of(reserveResp));
        when(toolRunner.run(started)).thenReturn(new ToolResult(80L));
        when(stateService.markCompleted(started.getId(), 50L)).thenReturn(completed);

        ActionResponse response = actionService.start(req);

        assertThat(response.status()).isEqualTo("COMPLETED");
        assertThat(response.actualCost()).isEqualTo(50L);
        verify(stateService).markCompleted(started.getId(), 50L);
    }
}