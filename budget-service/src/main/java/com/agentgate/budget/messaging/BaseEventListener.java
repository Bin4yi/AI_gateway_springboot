package com.agentgate.budget.messaging;

import com.agentgate.budget.entity.ProcessedEvent;
import com.agentgate.budget.repository.ProcessedEventRepository;
import com.agentgate.common.event.EventEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class BaseEventListener {

    private static final Logger log = LoggerFactory.getLogger(BaseEventListener.class);

    protected final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedEventRepository;

    protected BaseEventListener(
            ObjectMapper objectMapper,
            ProcessedEventRepository processedEventRepository
    ) {
        this.objectMapper = objectMapper;
        this.processedEventRepository = processedEventRepository;
    }

    protected final void onMessage(String json) {
        EventEnvelope envelope = parseEnvelope(json);
        if (processedEventRepository.existsById(envelope.eventId())) {
            log.info("Duplicate event {} ignored", envelope.eventId());
            return;
        }
        handle(envelope);
        processedEventRepository.save(new ProcessedEvent(envelope.eventId()));
    }

    protected abstract void handle(EventEnvelope envelope);

    private EventEnvelope parseEnvelope(String json) {
        try {
            EventEnvelope envelope = objectMapper.readValue(json, EventEnvelope.class);
            if (envelope == null || envelope.eventId() == null || envelope.eventType() == null) {
                throw new IllegalStateException("Malformed event envelope");
            }
            return envelope;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid event JSON", e);
        }
    }
}