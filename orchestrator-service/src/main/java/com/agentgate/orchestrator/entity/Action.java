package com.agentgate.orchestrator.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "actions")
public class Action {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String tenantId;

    @Column(nullable = false)
    private String agentId;

    @Column(nullable = false)
    private String tool;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> input;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActionStatus status;

    private UUID reservationId;

    @Column(nullable = false)
    private long estimatedCost;

    private Long actualCost;

    private String failureReason;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Action() {
    }

    public Action(String tenantId, String agentId, String tool, long estimatedCost, Map<String, Object> input) {
        Instant now = Instant.now();
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.agentId = agentId;
        this.tool = tool;
        this.estimatedCost = estimatedCost;
        this.input = input != null ? input : Map.of();
        this.status = ActionStatus.STARTED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markDenied() {
        this.status = ActionStatus.DENIED;
        this.updatedAt = Instant.now();
    }

    public void markNoBudget() {
        this.status = ActionStatus.NO_BUDGET;
        this.updatedAt = Instant.now();
    }

    public void markReserved(UUID reservationId) {
        this.reservationId = reservationId;
        this.updatedAt = Instant.now();
    }

    public void markCompleted(long actualCost) {
        this.status = ActionStatus.COMPLETED;
        this.actualCost = actualCost;
        this.updatedAt = Instant.now();
    }

    public void markFailed(String reason) {
        this.status = ActionStatus.FAILED;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getTenantId() { return tenantId; }
    public String getAgentId() { return agentId; }
    public String getTool() { return tool; }
    public Map<String, Object> getInput() { return input; }
    public ActionStatus getStatus() { return status; }
    public UUID getReservationId() { return reservationId; }
    public long getEstimatedCost() { return estimatedCost; }
    public Long getActualCost() { return actualCost; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}