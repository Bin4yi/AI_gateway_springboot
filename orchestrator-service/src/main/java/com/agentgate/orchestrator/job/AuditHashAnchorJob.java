package com.agentgate.orchestrator.job;

import com.agentgate.orchestrator.entity.AuditLog;
import com.agentgate.orchestrator.repository.AuditLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class AuditHashAnchorJob {

    private static final Logger log = LoggerFactory.getLogger(AuditHashAnchorJob.class);

    private final AuditLogRepository auditLogRepository;

    public AuditHashAnchorJob(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Scheduled(fixedDelayString = "${agentgate.audit.anchor-ms:3600000}")
    public void logLatestHashes() {
        List<String> tenants = auditLogRepository.findDistinctTenantIds();
        for (int i = 0; i < tenants.size(); i++) {
            String tenantId = tenants.get(i);
            Optional<AuditLog> latest = auditLogRepository.findTopByTenantIdOrderBySeqDesc(tenantId);
            if (latest.isPresent()) {
                AuditLog row = latest.get();
                log.info("AUDIT_ANCHOR tenant={} seq={} eventId={} currHash={}",
                        tenantId, row.getSeq(), row.getEventId(), row.getCurrHash());
            }
        }
    }
}