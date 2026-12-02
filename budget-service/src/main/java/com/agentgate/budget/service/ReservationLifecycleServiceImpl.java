package com.agentgate.budget.service;

import com.agentgate.budget.dao.BudgetRedisDao;
import com.agentgate.budget.entity.Budget;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.BudgetRepository;
import com.agentgate.budget.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

@Service
public class ReservationLifecycleServiceImpl implements ReservationLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(ReservationLifecycleServiceImpl.class);

    private final ReservationRepository reservationRepository;
    private final BudgetRepository budgetRepository;
    private final BudgetRedisDao budgetRedisDao;

    public ReservationLifecycleServiceImpl(
            ReservationRepository reservationRepository,
            BudgetRepository budgetRepository,
            BudgetRedisDao budgetRedisDao
    ) {
        this.reservationRepository = reservationRepository;
        this.budgetRepository = budgetRepository;
        this.budgetRedisDao = budgetRedisDao;
    }

    @Override
    @Transactional
    public void commit(UUID reservationId, long actualCost) {
        Reservation r = reservationRepository.findById(reservationId).orElse(null);
        if (r == null) {
            log.warn("Reservation {} not found; skipping commit", reservationId);
            return;
        }

        long cost = Math.min(actualCost, r.getEstimatedAmount()); // D15
        int changed = reservationRepository.transition(
                reservationId, ReservationStatus.HELD, ReservationStatus.COMMITTED, cost); // D18
        if (changed == 0) {
            log.info("Reservation {} already processed or expired; skipping commit", reservationId);
            return;
        }

        Budget budget = budgetRepository.findById(r.getTenantId())
                .orElseThrow(() -> new IllegalStateException("Budget missing for tenant " + r.getTenantId()));
        budget.addUsed(cost);
        budgetRepository.save(budget);

        String tenantId = r.getTenantId();
        long estimate = r.getEstimatedAmount();
        runAfterCommit(() -> budgetRedisDao.commit(tenantId, estimate, cost)); // D19
    }

    @Override
    @Transactional
    public void refund(UUID reservationId) {
        Reservation r = reservationRepository.findById(reservationId).orElse(null);
        if (r == null) {
            log.warn("Reservation {} not found; skipping refund", reservationId);
            return;
        }

        int changed = reservationRepository.transition(
                reservationId, ReservationStatus.HELD, ReservationStatus.REFUNDED, null); // D18
        if (changed == 0) {
            log.info("Reservation {} already processed or expired; skipping refund", reservationId);
            return;
        }

        String tenantId = r.getTenantId();
        long estimate = r.getEstimatedAmount();
        runAfterCommit(() -> budgetRedisDao.release(tenantId, estimate)); // D19
    }

    private void runAfterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}