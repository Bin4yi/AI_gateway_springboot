package com.agentgate.orchestrator.service;

import com.agentgate.orchestrator.dto.AuditVerifyResponse;

import java.util.UUID;

public interface AuditService {

    void record(UUID eventId, String tenantId, String eventType, String payloadJson);

    AuditVerifyResponse verify(String tenantId);
}