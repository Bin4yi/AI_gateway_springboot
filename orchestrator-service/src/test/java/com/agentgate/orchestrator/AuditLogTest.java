package com.agentgate.orchestrator;

import com.agentgate.orchestrator.dto.AuditVerifyResponse;
import com.agentgate.orchestrator.service.AuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "agentgate.tool.failure-rate=0.0"
})
class AuditLogTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    private AuditService auditService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void auditChain_validatesCleanRowsAndCatchesSqlTamper() {
        String tenant = "audit-t-" + UUID.randomUUID();
        UUID e1 = UUID.randomUUID();
        UUID e2 = UUID.randomUUID();
        UUID e3 = UUID.randomUUID();

        auditService.record(e1, tenant, "ACTION_COMPLETED", "{\"cost\":10,\"tool\":\"send_email\"}");
        auditService.record(e2, tenant, "ACTION_FAILED", "{\"reason\":\"HTTP 500\",\"cost\":0}");
        auditService.record(e3, tenant, "ACTION_COMPLETED", "{\"cost\":25,\"tool\":\"search\"}");

        // Duplicate eventId -> must be ignored (idempotent)
        auditService.record(e2, tenant, "ACTION_FAILED", "{\"reason\":\"HTTP 500\",\"cost\":0}");

        AuditVerifyResponse clean = auditService.verify(tenant);
        assertThat(clean.valid()).isTrue();
        assertThat(clean.count()).isEqualTo(3);
        assertThat(clean.brokenAt()).isNull();

        // Simulate an attacker tampering with row #2 directly in Postgres
        jdbcTemplate.update(
                "update audit_log set payload = '{\"cost\":9999}'::jsonb where event_id = ?",
                e2
        );

        AuditVerifyResponse tampered = auditService.verify(tenant);
        assertThat(tampered.valid()).isFalse();
        assertThat(tampered.count()).isEqualTo(3);
        assertThat(tampered.brokenAt()).isEqualTo(e2);
    }
}