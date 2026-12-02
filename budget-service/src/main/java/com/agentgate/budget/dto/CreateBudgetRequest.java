package com.agentgate.budget.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record CreateBudgetRequest(
        @NotBlank String tenantId,
        @Positive long totalLimit){
}
