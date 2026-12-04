package com.agentgate.budget;

import com.agentgate.budget.dto.BudgetResponse;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.job.ExpiryJob;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.BudgetService;
import com.agentgate.budget.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExpiryJobTest extends AbstractIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private ExpiryJob expiryJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void expiredHold_isMarkedExpiredAndReleasedOnce() {
        String tenant = "expiry-tenant-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        ReserveResponse res = budgetService.reserve(tenant, new ReserveRequest("act-exp-" + UUID.randomUUID(), 30L));
        UUID reservationId = res.reservationId(); // use res.reservationId() if your record names it reservationId

        // Backdate expires_at so the reservation looks 10 minutes overdue
        jdbcTemplate.update(
                "update reservations set expires_at = now() - interval '10 minutes' where id = ?",
                reservationId
        );

        // Run expiry job once -> should expire and refund 30
        expiryJob.run();

        Reservation updated = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        BudgetResponse afterFirst = budgetService.get(tenant);
        assertThat(afterFirst.reserved()).isEqualTo(0L);
        assertThat(afterFirst.available()).isEqualTo(100L);

        // Run expiry job a second time -> must NOT double-refund
        expiryJob.run();

        BudgetResponse afterSecond = budgetService.get(tenant);
        assertThat(afterSecond.available()).isEqualTo(100L);
    }
}