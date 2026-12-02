package com.agentgate.budget.controller;

import com.agentgate.budget.dto.BudgetResponse;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.service.BudgetService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.agentgate.common.idempotency.Idempotent;

@RestController
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BudgetResponse create(@Valid @RequestBody CreateBudgetRequest request) {
        return budgetService.create(request);
    }

    @GetMapping("/{tenantId}")
    public BudgetResponse get(@PathVariable String tenantId) {
        return budgetService.get(tenantId);
    }

    @Idempotent
    @PostMapping("/{tenantId}/reserve")
    @ResponseStatus(HttpStatus.CREATED)
    public ReserveResponse reserve(
            @PathVariable String tenantId,
            @Valid @RequestBody ReserveRequest request
    ) {
        return budgetService.reserve(tenantId, request);
    }
}