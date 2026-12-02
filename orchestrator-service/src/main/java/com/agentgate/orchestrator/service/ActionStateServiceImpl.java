package com.agentgate.orchestrator.service;

import com.agentgate.common.event.ActionCompletedPayload;
import com.agentgate.common.event.ActionFailedPayload;
import com.agentgate.common.event.EventEnvelope;
import com.agentgate.common.event.EventTypes;
import com.agentgate.orchestrator.dto.CreateActionRequest;
import com.agentgate.orchestrator.entity.Action;
import com.agentgate.orchestrator.entity.OutboxEvent;
import com.agentgate.orchestrator.exception.ActionNotFoundException;
import com.agentgate.orchestrator.repository.ActionRepository;
import com.agentgate.orchestrator.repository.OutboxRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class ActionStateServiceImpl implements ActionStateService {

    private final ActionRepository actionRepository;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public ActionStateServiceImpl(
            ActionRepository actionRepository,
            OutboxRepository outboxRepository,
            ObjectMapper objectMapper
    ) {
        this.actionRepository = actionRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public Action create(CreateActionRequest request) {
        Action action = new Action(
                request.tenantId(),
                request.agentId(),
                request.tool(),
                request.estimatedCost(),
                request.input()
        );
        return actionRepository.save(action);
    }

    @Override
    @Transactional
    public Action markDenied(UUID id) {
        Action action = load(id);
        action.markDenied();
        return actionRepository.save(action);
    }

    @Override
    @Transactional
    public Action markNoBudget(UUID id) {
        Action action = load(id);
        action.markNoBudget();
        return actionRepository.save(action);
    }

    @Override
    @Transactional
    public Action markReserved(UUID id, UUID reservationId) {
        Action action = load(id);
        action.markReserved(reservationId);
        return actionRepository.save(action);
    }

    @Override
    @Transactional
    public Action markCompleted(UUID id, long actualCost) {
        Action action = load(id);
        action.markCompleted(actualCost);
        Action saved = actionRepository.save(action);

        ActionCompletedPayload payload = new ActionCompletedPayload(
                saved.getId(),
                saved.getTenantId(),
                saved.getReservationId(),
                actualCost
        );
        saveOutbox(saved, EventTypes.ACTION_COMPLETED, payload);
        return saved;
    }

    @Override
    @Transactional
    public Action markFailed(UUID id, String reason) {
        Action action = load(id);
        action.markFailed(reason);
        Action saved = actionRepository.save(action);

        if (saved.getReservationId() != null) {
            ActionFailedPayload payload = new ActionFailedPayload(
                    saved.getId(),
                    saved.getTenantId(),
                    saved.getReservationId(),
                    reason
            );
            saveOutbox(saved, EventTypes.ACTION_FAILED, payload);
        }
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public Action get(UUID id) {
        return load(id);
    }

    private void saveOutbox(Action action, String eventType, Object payload) {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        EventEnvelope envelope = new EventEnvelope(
                eventId,
                eventType,
                now,
                objectMapper.valueToTree(payload)
        );
        String json = toJson(envelope);
        OutboxEvent outbox = new OutboxEvent(
                eventId,
                action.getId(),
                action.getTenantId(),
                eventType,
                json,
                now
        );
        outboxRepository.save(outbox);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox event", e);
        }
    }

    private Action load(UUID id) {
        return actionRepository.findById(id)
                .orElseThrow(() -> new ActionNotFoundException(id));
    }
}