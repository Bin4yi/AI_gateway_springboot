package com.agentgate.orchestrator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

import java.util.Map;

public record CreateActionRequest(
        @NotBlank String tenantId,
        @NotBlank String agentId,
        @NotBlank String tool,
        @Positive long estimatedCost,
        Map<String, Object> input
) {
}