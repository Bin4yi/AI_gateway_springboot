package com.agentgate.orchestrator.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);

    private final OutboxPublisherService publisherService;

    public OutboxPoller(OutboxPublisherService publisherService) {
        this.publisherService = publisherService;
    }

    @Scheduled(fixedDelay = 500)
    public void poll() {
        try {
            int sent = publisherService.publishBatch();
            if (sent > 0) {
                log.info("Published {} outbox events to Kafka", sent);
            }
        } catch (Exception e) {
            log.warn("Outbox poll failed (will retry): {}", e.getMessage());
        }
    }
}