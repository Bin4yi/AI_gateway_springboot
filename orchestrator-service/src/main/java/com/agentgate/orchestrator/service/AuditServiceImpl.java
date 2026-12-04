package com.agentgate.orchestrator.service;

import com.agentgate.orchestrator.dto.AuditVerifyResponse;
import com.agentgate.orchestrator.entity.AuditLog;
import com.agentgate.orchestrator.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuditServiceImpl implements AuditService {

    private static final String GENESIS_HASH = "0".repeat(64);

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper canonicalMapper;

    public AuditServiceImpl(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
        this.canonicalMapper = JsonMapper.builder()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                .build();
    }

    @Override
    @Transactional
    public void record(UUID eventId, String tenantId, String eventType, String payloadJson) {
        // Serialize concurrent audit writes for this tenant only
        auditLogRepository.lockTenant(tenantId);

        if (auditLogRepository.existsById(eventId)) {
            return;
        }

        Optional<AuditLog> latest = auditLogRepository.findTopByTenantIdOrderBySeqDesc(tenantId);
        String prevHash = latest.isPresent() ? latest.get().getCurrHash() : GENESIS_HASH;

        String canonicalPayload = canonicalizeJson(payloadJson);
        String currHash = computeHash(prevHash, eventId, eventType, canonicalPayload);

        AuditLog entry = new AuditLog(
                eventId,
                tenantId,
                eventType,
                canonicalPayload,
                Instant.now(),
                prevHash,
                currHash
        );
        auditLogRepository.save(entry);
    }

    @Override
    @Transactional(readOnly = true)
    public AuditVerifyResponse verify(String tenantId) {
        List<AuditLog> rows = auditLogRepository.findByTenantIdOrderBySeqAsc(tenantId);
        String expectedPrevHash = GENESIS_HASH;

        for (int i = 0; i < rows.size(); i++) {
            AuditLog row = rows.get(i);

            if (!expectedPrevHash.equals(row.getPrevHash())) {
                return new AuditVerifyResponse(tenantId, rows.size(), false, row.getEventId());
            }

            String canonicalPayload = canonicalizeJson(row.getPayload());
            String expectedCurrHash = computeHash(
                    row.getPrevHash(),
                    row.getEventId(),
                    row.getEventType(),
                    canonicalPayload
            );

            if (!expectedCurrHash.equals(row.getCurrHash())) {
                return new AuditVerifyResponse(tenantId, rows.size(), false, row.getEventId());
            }

            expectedPrevHash = row.getCurrHash();
        }

        return new AuditVerifyResponse(tenantId, rows.size(), true, null);
    }

    private String canonicalizeJson(String rawJson) {
        try {
            Object parsed = canonicalMapper.readValue(rawJson, Object.class);
            return canonicalMapper.writeValueAsString(parsed);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to canonicalize audit payload JSON", e);
        }
    }

    private String computeHash(String prevHash, UUID eventId, String eventType, String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input = prevHash + "|" + eventId + "|" + eventType + "|" + payload;
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}