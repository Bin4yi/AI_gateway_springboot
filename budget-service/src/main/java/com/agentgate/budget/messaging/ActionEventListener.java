package com.agentgate.budget.messaging;

import com.agentgate.budget.repository.ProcessedEventRepository;
import com.agentgate.budget.service.ReservationLifecycleService;
import com.agentgate.common.event.ActionCompletedPayload;
import com.agentgate.common.event.ActionFailedPayload;
import com.agentgate.common.event.EventEnvelope;
import com.agentgate.common.event.EventTypes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ActionEventListener extends BaseEventListener {

    private static final Logger log = LoggerFactory.getLogger(ActionEventListener.class);

    private final ReservationLifecycleService lifecycleService;

    public ActionEventListener(
            ObjectMapper objectMapper,
            ProcessedEventRepository processedEventRepository,
            ReservationLifecycleService lifecycleService
    ) {
        super(objectMapper, processedEventRepository);
        this.lifecycleService = lifecycleService;
    }

    @KafkaListener(topics = "action-events", groupId = "budget-service")
    @Transactional
    public void listen(String json) {
        onMessage(json);
    }

    @Override
    protected void handle(EventEnvelope envelope) {
        try {
            if (EventTypes.ACTION_COMPLETED.equals(envelope.eventType())) {
                ActionCompletedPayload payload =
                        objectMapper.treeToValue(envelope.payload(), ActionCompletedPayload.class);
                lifecycleService.commit(payload.reservationId(), payload.realCost());
            } else if (EventTypes.ACTION_FAILED.equals(envelope.eventType())) {
                ActionFailedPayload payload =
                        objectMapper.treeToValue(envelope.payload(), ActionFailedPayload.class);
                lifecycleService.refund(payload.reservationId());
            } else {
                log.debug("Ignoring event type {}", envelope.eventType());
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid payload for " + envelope.eventType(), e);
        }
    }
}