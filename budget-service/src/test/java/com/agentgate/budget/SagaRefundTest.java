package com.agentgate.budget;

import com.agentgate.budget.dto.BudgetResponse;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.ProcessedEventRepository;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.BudgetService;
import com.agentgate.budget.support.AbstractIntegrationTest;
import com.agentgate.common.event.ActionFailedPayload;
import com.agentgate.common.event.EventEnvelope;
import com.agentgate.common.event.EventTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class SagaRefundTest extends AbstractIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void actionFailed_refundsFullBalanceAndIgnoresReplay() throws Exception {
        String tenant = "saga-refund-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));

        ReserveResponse res = budgetService.reserve(
                tenant, new ReserveRequest("act-saga-" + UUID.randomUUID(), 50L));
        assertThat(budgetService.get(tenant).available()).isEqualTo(50L);

        UUID eventId = UUID.randomUUID();
        ActionFailedPayload payload = new ActionFailedPayload(
                UUID.randomUUID(), tenant, res.reservationId(), "Simulated tool failure");
        String json = objectMapper.writeValueAsString(
                new EventEnvelope(eventId, EventTypes.ACTION_FAILED, Instant.now(), objectMapper.valueToTree(payload)));

        // First delivery -> should refund 50 back to 100
        kafkaTemplate.send("action-events", tenant, json).get();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Reservation updated = reservationRepository.findById(res.reservationId()).orElseThrow();
            assertThat(updated.getStatus()).isEqualTo(ReservationStatus.REFUNDED);

            BudgetResponse afterRefund = budgetService.get(tenant);
            assertThat(afterRefund.reserved()).isEqualTo(0L);
            assertThat(afterRefund.available()).isEqualTo(100L);
            assertThat(processedEventRepository.existsById(eventId)).isTrue();
        });

        // Replay the exact same event -> must NOT double-refund
        kafkaTemplate.send("action-events", tenant, json).get();

        // Also send a brand-new eventId for the same reservation -> D18 must still block double-refund
        UUID secondEventId = UUID.randomUUID();
        String secondJson = objectMapper.writeValueAsString(
                new EventEnvelope(secondEventId, EventTypes.ACTION_FAILED, Instant.now(), objectMapper.valueToTree(payload)));
        kafkaTemplate.send("action-events", tenant, secondJson).get();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(processedEventRepository.existsById(secondEventId)).isTrue();
            BudgetResponse afterReplay = budgetService.get(tenant);
            assertThat(afterReplay.reserved()).isEqualTo(0L);
            assertThat(afterReplay.available()).isEqualTo(100L);
        });
    }
}