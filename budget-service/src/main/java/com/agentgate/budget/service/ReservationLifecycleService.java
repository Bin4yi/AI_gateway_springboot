package com.agentgate.budget.service;

import java.util.UUID;

public interface ReservationLifecycleService {

    void commit(UUID reservationId, long actualCost);

    void refund(UUID reservationId);
}