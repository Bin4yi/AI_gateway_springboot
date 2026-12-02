package com.agentgate.orchestrator.client.dto;

public record CheckResponse(boolean allowed, String reason) {
}