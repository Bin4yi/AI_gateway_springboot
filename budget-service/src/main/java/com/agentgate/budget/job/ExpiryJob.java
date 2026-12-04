package com.agentgate.budget.job;

import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.ReservationExpiryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class ExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ExpiryJob.class);
    private static final int BATCH_SIZE = 100;

    private final ReservationRepository reservationRepository;
    private final ReservationExpiryService expiryService;

    public ExpiryJob(
            ReservationRepository reservationRepository,
            ReservationExpiryService expiryService
    ) {
        this.reservationRepository = reservationRepository;
        this.expiryService = expiryService;
    }

    @Scheduled(fixedDelayString = "${agentgate.expiry.poll-ms:60000}")
    public void run() {
        List<UUID> expiredIds = reservationRepository.findExpiredIds(
                ReservationStatus.HELD,
                Instant.now(),
                PageRequest.of(0, BATCH_SIZE)
        );

        int expiredCount = 0;
        for (int i = 0; i < expiredIds.size(); i++) {
            UUID id = expiredIds.get(i);
            try {
                boolean expired = expiryService.expireOne(id);
                if (expired) {
                    expiredCount++;
                }
            } catch (RuntimeException e) {
                log.warn("Failed to expire reservation {}: {}", id, e.getMessage());
            }
        }

        if (expiredCount > 0) {
            log.info("Expired {} stale HELD reservations", expiredCount);
        }
    }
}