package com.agentgate.budget;

import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import com.agentgate.budget.repository.ProcessedEventRepository;
import com.agentgate.budget.repository.ReservationRepository;
import com.agentgate.budget.service.BudgetService;
import com.agentgate.budget.support.AbstractIntegrationTest;
import com.agentgate.common.event.ActionCompletedPayload;
import com.agentgate.common.event.ActionFailedPayload;
import com.agentgate.common.event.EventEnvelope;
import com.agentgate.common.event.EventTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class ActionEventListenerTest extends AbstractIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void actionCompleted_commitsReservationAndUpdatesRedis() throws Exception {
        String tenant = "k-commit-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));
        ReserveResponse res = budgetService.reserve(tenant, new ReserveRequest("act-c1-" + UUID.randomUUID(), 50L));

        UUID eventId = UUID.randomUUID();
        ActionCompletedPayload payload = new ActionCompletedPayload(
                UUID.randomUUID(), tenant, res.reservationId(), 32L);
        String json = objectMapper.writeValueAsString(
                new EventEnvelope(eventId, EventTypes.ACTION_COMPLETED, Instant.now(), objectMapper.valueToTree(payload)));

        kafkaTemplate.send("action-events", tenant, json).get();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Reservation updated = reservationRepository.findById(res.reservationId()).orElseThrow();
            assertThat(updated.getStatus()).isEqualTo(ReservationStatus.COMMITTED);
            assertThat(updated.getActualCost()).isEqualTo(32L);
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("0");
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "used")).isEqualTo("32");
            assertThat(processedEventRepository.existsById(eventId)).isTrue();
        });
    }

    @Test
    void duplicateEventId_processedOnce() throws Exception {
        String tenant = "k-dup-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));
        ReserveResponse res = budgetService.reserve(tenant, new ReserveRequest("act-d1-" + UUID.randomUUID(), 50L));

        UUID eventId = UUID.randomUUID();
        ActionCompletedPayload payload = new ActionCompletedPayload(
                UUID.randomUUID(), tenant, res.reservationId(), 30L);
        String json = objectMapper.writeValueAsString(
                new EventEnvelope(eventId, EventTypes.ACTION_COMPLETED, Instant.now(), objectMapper.valueToTree(payload)));

        kafkaTemplate.send("action-events", tenant, json).get();
        kafkaTemplate.send("action-events", tenant, json).get();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(processedEventRepository.existsById(eventId)).isTrue();
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("0");
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "used")).isEqualTo("30");
        });
    }

    @Test
    void actionFailed_refundsReservationAndReleasesRedis() throws Exception {
        String tenant = "k-fail-" + UUID.randomUUID();
        budgetService.create(new CreateBudgetRequest(tenant, 100L));
        ReserveResponse res = budgetService.reserve(tenant, new ReserveRequest("act-f1-" + UUID.randomUUID(), 50L));

        UUID eventId = UUID.randomUUID();
        ActionFailedPayload payload = new ActionFailedPayload(
                UUID.randomUUID(), tenant, res.reservationId(), "HTTP 500");
        String json = objectMapper.writeValueAsString(
                new EventEnvelope(eventId, EventTypes.ACTION_FAILED, Instant.now(), objectMapper.valueToTree(payload)));

        kafkaTemplate.send("action-events", tenant, json).get();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Reservation updated = reservationRepository.findById(res.reservationId()).orElseThrow();
            assertThat(updated.getStatus()).isEqualTo(ReservationStatus.REFUNDED);
            assertThat(updated.getActualCost()).isNull();
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "reserved")).isEqualTo("0");
            assertThat(redisTemplate.opsForHash().get("budget:" + tenant, "used")).isEqualTo("0");
        });
    }

    @Test
    void invalidJson_routedToDeadLetterTopic() throws Exception {
        String poison = "not-valid-json-" + UUID.randomUUID();

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        kafkaTemplate.send("action-events", "poison-tenant", poison).get();

        AtomicBoolean found = new AtomicBoolean(false);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(Collections.singletonList("action-events.DLT"));
            await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> rec : records) {
                    if (poison.equals(rec.value())) {
                        found.set(true);
                    }
                }
                assertThat(found.get()).isTrue();
            });
        }
    }
}