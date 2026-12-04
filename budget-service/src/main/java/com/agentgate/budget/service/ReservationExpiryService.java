package com.agentgate.budget.service;

import com.agentgate.budget.dao.BudgetRedisDao;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.UUID;

@Service
public class ReservationExpiryService {

    private final ReservationRepository reservationRepository;
    private final BudgetRedisDao budgetRedisDao;
    private final MeterRegistry meterRegistry;

    public ReservationExpiryService(
            ReservationRepository reservationRepository,
            BudgetRedisDao budgetRedisDao,
            MeterRegistry meterRegistry
    ) {
        this.reservationRepository = reservationRepository;
        this.budgetRedisDao = budgetRedisDao;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public boolean expireOne(UUID reservationId) {
        Reservation reservation = reservationRepository.findById(reservationId).orElse(null);
        if (reservation == null || reservation.getStatus() != ReservationStatus.HELD) {
            return false;
        }

        int updated = reservationRepository.transition(
                reservation.getId(),
                ReservationStatus.HELD,
                ReservationStatus.EXPIRED,
                0L
        );
        if (updated == 0) {
            return false;
        }

        String tenantId = reservation.getTenantId();
        long amount = reservation.getEstimatedAmount();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                budgetRedisDao.release(tenantId, amount);
            }
        });
        meterRegistry.counter("agentgate.reservations.expired.total").increment();
        return true;
    }
}