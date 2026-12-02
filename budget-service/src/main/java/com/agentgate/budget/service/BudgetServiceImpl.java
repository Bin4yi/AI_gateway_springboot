package com.agentgate.budget.service;

import com.agentgate.budget.dao.BudgetRedisDao;
import com.agentgate.budget.dto.BudgetResponse;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.Budget;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.exception.BudgetAlreadyExistsException;
import com.agentgate.budget.exception.BudgetExceededException;
import com.agentgate.budget.exception.BudgetNotFoundException;
import com.agentgate.budget.repository.BudgetRepository;
import com.agentgate.budget.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class BudgetServiceImpl implements BudgetService {

    private final BudgetRepository budgetRepository;
    private final ReservationRepository reservationRepository;
    private final BudgetRedisDao budgetRedisDao;

    public BudgetServiceImpl(
            BudgetRepository budgetRepository,
            ReservationRepository reservationRepository,
            BudgetRedisDao budgetRedisDao
    ) {
        this.budgetRepository = budgetRepository;
        this.reservationRepository = reservationRepository;
        this.budgetRedisDao = budgetRedisDao;
    }

    @Override
    @Transactional
    public BudgetResponse create(CreateBudgetRequest request) {
        if (budgetRepository.existsById(request.tenantId())) {
            throw new BudgetAlreadyExistsException("Budget already exists for tenant: " + request.tenantId());
        }

        Budget budget = new Budget(request.tenantId(), request.totalLimit());
        budgetRepository.save(budget);
        budgetRedisDao.init(request.tenantId(), request.totalLimit(), 0L, 0L);

        return new BudgetResponse(
                request.tenantId(),
                request.totalLimit(),
                0L,
                0L,
                request.totalLimit()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public BudgetResponse get(String tenantId) {
        Map<Object, Object> data = budgetRedisDao.read(tenantId);
        if (!data.isEmpty()) {
            long limit = Long.parseLong(String.valueOf(data.get("limit")));
            long used = Long.parseLong(String.valueOf(data.get("used")));
            long reserved = Long.parseLong(String.valueOf(data.get("reserved")));
            long available = limit - used - reserved;
            return new BudgetResponse(tenantId, limit, used, reserved, available);
        }

        Budget budget = budgetRepository.findById(tenantId)
                .orElseThrow(() -> new BudgetNotFoundException("Budget not found for tenant: " + tenantId));

        long available = budget.getTotalLimit() - budget.getUsed() - budget.getReserved();
        return new BudgetResponse(
                budget.getTenantId(),
                budget.getTotalLimit(),
                budget.getUsed(),
                budget.getReserved(),
                available
        );
    }

    // NO @Transactional on purpose (Decision D5):
    // save() commits inside the try block, so a DB error is caught and Redis is released.
    @Override
    public ReserveResponse reserve(String tenantId, ReserveRequest request) {
        boolean reserved = budgetRedisDao.reserve(tenantId, request.amount());
        if (!reserved) {
            throw new BudgetExceededException("Not enough budget for tenant: " + tenantId);
        }

        try {
            Reservation reservation = new Reservation(tenantId, request.actionId(), request.amount());
            Reservation saved = reservationRepository.save(reservation);
            return toResponse(saved);
        } catch (RuntimeException e) {
            budgetRedisDao.release(tenantId, request.amount());
            throw e;
        }
    }

    private ReserveResponse toResponse(Reservation r) {
        return new ReserveResponse(
                r.getId(),
                r.getTenantId(),
                r.getActionId(),
                r.getEstimatedAmount(),
                r.getStatus().name(),
                r.getExpiresAt()
        );
    }
}