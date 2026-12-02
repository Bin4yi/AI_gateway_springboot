package com.agentgate.common.event;

import java.util.UUID;

public record ActionFailedPayload(
        UUID actionId,
        String tenantId,
        UUID reservationId,
        String reason
) {
}