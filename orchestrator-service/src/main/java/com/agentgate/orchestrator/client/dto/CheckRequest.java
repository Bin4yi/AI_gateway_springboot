package com.agentgate.orchestrator.client.dto;

public record CheckRequest(String tenantId, String agentId, String tool) {
}