package com.agentgate.orchestrator.repository;

import com.agentgate.orchestrator.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    Optional<AuditLog> findTopByTenantIdOrderBySeqDesc(String tenantId);

    List<AuditLog> findByTenantIdOrderBySeqAsc(String tenantId);

    @Query("select distinct a.tenantId from AuditLog a")
    List<String> findDistinctTenantIds();

    @Query(value = "SELECT pg_advisory_xact_lock(hashtext(:tenantId))", nativeQuery = true)
    void lockTenant(@Param("tenantId") String tenantId);
}