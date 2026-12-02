package com.agentgate.budget.service;

import com.agentgate.budget.dao.BudgetRedisDao;
import com.agentgate.budget.entity.Budget;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.BudgetRepository;
import com.agentgate.budget.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class BudgetRebuildServiceImpl implements BudgetRebuildService {

    private static final Logger log = LoggerFactory.getLogger(BudgetRebuildServiceImpl.class);

    private final BudgetRepository budgetRepository;
    private final ReservationRepository reservationRepository;
    private final BudgetRedisDao budgetRedisDao;

    public BudgetRebuildServiceImpl(
            BudgetRepository budgetRepository,
            ReservationRepository reservationRepository,
            BudgetRedisDao budgetRedisDao
    ) {
        this.budgetRepository = budgetRepository;
        this.reservationRepository = reservationRepository;
        this.budgetRedisDao = budgetRedisDao;
    }

    @Override
    @Transactional(readOnly = true)
    public void rebuildAll() {
        List<Budget> budgets = budgetRepository.findAll();
        for (Budget budget : budgets) {
            String tenantId = budget.getTenantId();
            long limit = budget.getTotalLimit();
            long reserved = reservationRepository.sumEstimated(tenantId, ReservationStatus.HELD);
            long used = reservationRepository.sumActual(tenantId, ReservationStatus.COMMITTED);
            budgetRedisDao.init(tenantId, limit, used, reserved);
        }
        log.info("Rebuilt {} tenant budgets in Redis from Postgres", budgets.size());
    }
}