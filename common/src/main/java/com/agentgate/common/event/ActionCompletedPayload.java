package com.agentgate.common.event;

import java.util.UUID;

public record ActionCompletedPayload(
        UUID actionId,
        String tenantId,
        UUID reservationId,
        long realCost
) {
}