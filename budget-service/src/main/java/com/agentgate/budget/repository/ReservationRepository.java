package com.agentgate.budget.repository;

import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.entity.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;

import java.util.UUID;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    @Query("select coalesce(sum(r.estimatedAmount), 0) from Reservation r where r.tenantId = :tenantId and r.status = :status")
    long sumEstimated(@Param("tenantId") String tenantId, @Param("status") ReservationStatus status);

    @Query("select coalesce(sum(r.actualCost), 0) from Reservation r where r.tenantId = :tenantId and r.status = :status")
    long sumActual(@Param("tenantId") String tenantId, @Param("status") ReservationStatus status);

    long countByTenantIdAndStatus(String tenantId, ReservationStatus status);

    @Modifying
    @Query("""
        update Reservation r
        set r.status = :to, r.actualCost = :cost
        where r.id = :id and r.status = :from
        """)
    int transition(
            @Param("id") UUID id,
            @Param("from") ReservationStatus from,
            @Param("to") ReservationStatus to,
            @Param("cost") Long cost
    );

    @Query("""
        select r.id from Reservation r
        where r.status = :status and r.expiresAt < :now
        order by r.expiresAt asc
        """)
    List<UUID> findExpiredIds(
            @Param("status") ReservationStatus status,
            @Param("now") Instant now,
            Pageable pageable
    );
}
