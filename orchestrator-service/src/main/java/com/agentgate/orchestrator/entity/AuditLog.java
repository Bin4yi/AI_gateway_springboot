package com.agentgate.orchestrator.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_log")
public class AuditLog {

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "seq", insertable = false, updatable = false)
    private Long seq;

    @Column(name = "tenant_id", nullable = false, length = 128)
    private String tenantId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "prev_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String prevHash;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "curr_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String currHash;

    protected AuditLog() {
    }

    public AuditLog(
            UUID eventId,
            String tenantId,
            String eventType,
            String payload,
            Instant receivedAt,
            String prevHash,
            String currHash
    ) {
        this.eventId = eventId;
        this.tenantId = tenantId;
        this.eventType = eventType;
        this.payload = payload;
        this.receivedAt = receivedAt;
        this.prevHash = prevHash;
        this.currHash = currHash;
    }

    public UUID getEventId() { return eventId; }
    public Long getSeq() { return seq; }
    public String getTenantId() { return tenantId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public Instant getReceivedAt() { return receivedAt; }
    public String getPrevHash() { return prevHash; }
    public String getCurrHash() { return currHash; }
}
