package com.agentgate.budget.service;

import com.agentgate.budget.dto.BudgetResponse;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;

public interface BudgetService {

    BudgetResponse create(CreateBudgetRequest request);

    BudgetResponse get(String tenantId);

    ReserveResponse reserve(String tenantId, ReserveRequest request);
}
