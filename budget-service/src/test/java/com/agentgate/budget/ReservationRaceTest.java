package com.agentgate.budget;

import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.exception.BudgetExceededException;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.BudgetService;
import com.agentgate.budget.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationRaceTest extends AbstractIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void concurrentReserves_neverOverspend() throws InterruptedException {
        String tenant = "race-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        int threads = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int id = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    startGate.await();
                    budgetService.reserve(tenant, new ReserveRequest(tenant + "-act-" + id, 1L)) ;
                    success.incrementAndGet();
                } catch (BudgetExceededException e) {
                    refused.incrementAndGet();
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
        startGate.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(success.get()).isEqualTo(100);
        assertThat(refused.get()).isEqualTo(100);
        assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("100");
        assertThat(reservationRepository.countByTenantIdAndStatus(tenant, ReservationStatus.HELD))
                .isEqualTo(100L);
    }

    @Test
    void duplicateActionId_releasesRedisHold() {
        String tenant = "undo-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        budgetService.reserve(tenant, new ReserveRequest("same", 10L));

        assertThatThrownBy(() -> budgetService.reserve(tenant, new ReserveRequest("same", 10L)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("10");
        assertThat(reservationRepository.countByTenantIdAndStatus(tenant, ReservationStatus.HELD))
                .isEqualTo(1L);
    }
}