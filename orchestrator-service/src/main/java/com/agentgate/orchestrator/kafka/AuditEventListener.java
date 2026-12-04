package com.agentgate.orchestrator.kafka;

import com.agentgate.common.event.EventEnvelope;
import com.agentgate.orchestrator.service.AuditService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class AuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AuditEventListener(AuditService auditService, ObjectMapper objectMapper) {
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "action-events", groupId = "audit")
    public void onEvent(String message) throws Exception {
        EventEnvelope envelope = objectMapper.readValue(message, EventEnvelope.class);
        JsonNode payload = envelope.payload();

        String tenantId = payload.path("tenantId").asText("");
        if (tenantId.isBlank()) {
            log.warn("Skipping audit for event {} with missing tenantId", envelope.eventId());
            return;
        }

        auditService.record(
                envelope.eventId(),
                tenantId,
                envelope.eventType(), // use envelope.type() if your record names it type
                objectMapper.writeValueAsString(payload)
        );
    }
}