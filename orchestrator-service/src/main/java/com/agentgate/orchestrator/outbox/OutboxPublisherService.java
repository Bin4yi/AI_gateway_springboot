package com.agentgate.orchestrator.outbox;

import com.agentgate.orchestrator.config.KafkaConfig;
import com.agentgate.orchestrator.entity.OutboxEvent;
import com.agentgate.orchestrator.repository.OutboxRepository;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class OutboxPublisherService {

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OutboxPublisherService(
            OutboxRepository outboxRepository,
            KafkaTemplate<String, String> kafkaTemplate
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Transactional
    public int publishBatch() {
        List<OutboxEvent> batch = outboxRepository.findNextBatchToSend();
        for (OutboxEvent event : batch) {
            try {
                kafkaTemplate.send(
                        KafkaConfig.ACTION_EVENTS_TOPIC,
                        event.getTenantId(),
                        event.getPayload()
                ).get(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while sending outbox event " + event.getId(), e);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to send outbox event " + event.getId(), e);
            }
            event.markSent(Instant.now());
        }
        return batch.size();
    }
}