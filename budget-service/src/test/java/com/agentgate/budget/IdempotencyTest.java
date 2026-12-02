package com.agentgate.budget;

import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.BudgetService;
import com.agentgate.budget.support.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class IdempotencyTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void sameKeyTwice_changesBudgetOnce() throws Exception {
        String tenant = "idem-" + UUID.randomUUID();
        String key = "k1-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        String body = """
                {"actionId":"a-1","amount":30}
                """;

        MvcResult first = mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult second = mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        ReserveResponse r1 = objectMapper.readValue(first.getResponse().getContentAsString(), ReserveResponse.class);
        ReserveResponse r2 = objectMapper.readValue(second.getResponse().getContentAsString(), ReserveResponse.class);

        assertThat(r2).isEqualTo(r1);
        assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("30");
        assertThat(reservationRepository.countByTenantIdAndStatus(tenant, ReservationStatus.HELD)).isEqualTo(1L);
    }

    @Test
    void differentKeys_changeBudgetTwice() throws Exception {
        String tenant = "idem-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .header("Idempotency-Key", "k1-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actionId":"act-1","amount":30}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .header("Idempotency-Key", "k2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actionId":"act-2","amount":30}
                                """))
                .andExpect(status().isCreated());

        assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("60");
        assertThat(reservationRepository.countByTenantIdAndStatus(tenant, ReservationStatus.HELD)).isEqualTo(2L);
    }

    @Test
    void missingKey_returns400() throws Exception {
        String tenant = "idem-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actionId":"act-missing","amount":10}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void failedRequest_deletesKey() throws Exception {
        String tenant = "idem-" + UUID.randomUUID();
        String key = "k3-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 10L));

        mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actionId":"act-too-big","amount":50}
                                """))
                .andExpect(status().isConflict());

        assertThat(redisTemplate.hasKey("idem:" + key)).isFalse();
    }

    @Test
    void sameKeyAtTheSameTime_runsOnce() throws Exception {
        String tenant = "idem-" + UUID.randomUUID();
        String key = "k4-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        String body = """
                {"actionId":"act-race","amount":30}
                """;

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Integer> statuses = new CopyOnWriteArrayList<>();

        for (int i = 0; i < 2; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    startGate.await();
                    int code = mockMvc.perform(post("/budgets/{tenant}/reserve", tenant)
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    statuses.add(code);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        startGate.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        assertThat(statuses).hasSize(2);
        assertThat(statuses).contains(201);
        assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("30");
        assertThat(reservationRepository.countByTenantIdAndStatus(tenant, ReservationStatus.HELD)).isEqualTo(1L);
    }
}