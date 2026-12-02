package com.agentgate.orchestrator.client.dto;

import java.time.Instant;
import java.util.UUID;

public record ReserveResponse(
        UUID reservationId,
        String tenantId,
        String actionId,
        long amount,
        String status,
        Instant expiresAt
) {
}