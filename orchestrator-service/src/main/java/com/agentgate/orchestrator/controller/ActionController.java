package com.agentgate.orchestrator.controller;

import com.agentgate.orchestrator.dto.ActionResponse;
import com.agentgate.orchestrator.dto.CreateActionRequest;
import com.agentgate.orchestrator.service.ActionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.UUID;

@RestController
@RequestMapping("/actions")
public class ActionController {

    private final ActionService actionService;
    private final MeterRegistry meterRegistry;

    public ActionController(ActionService actionService, MeterRegistry meterRegistry) {
        this.actionService = actionService;
        this.meterRegistry = meterRegistry;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ActionResponse start(@Valid @RequestBody CreateActionRequest request) {
        ActionResponse response = actionService.start(request);
        meterRegistry.counter("agentgate.actions.total",
                "status", response.status(),
                "tool", request.tool()
        ).increment();
        return response;
    }

    @GetMapping("/{id}")
    public ActionResponse get(@PathVariable UUID id) {
        return actionService.get(id);
    }
}