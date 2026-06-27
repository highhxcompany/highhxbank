package com.enterprise.banking.repository;

import com.enterprise.banking.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    Page<AuditLog> findByActorIdOrderByTimestampDesc(UUID actorId, Pageable pageable);

    Page<AuditLog> findByEntityTypeAndEntityIdOrderByTimestampDesc(String entityType, String entityId, Pageable pageable);

    @Query("SELECT a FROM AuditLog a WHERE a.timestamp BETWEEN :from AND :to ORDER BY a.timestamp DESC")
    Page<AuditLog> findByTimestampRange(@Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    @Query("SELECT a FROM AuditLog a WHERE a.action = :action AND a.outcome = 'FAILURE' AND a.timestamp > :since")
    List<AuditLog> findFailedActions(@Param("action") String action, @Param("since") Instant since);

    @Query("SELECT a FROM AuditLog a WHERE a.correlationId = :correlationId ORDER BY a.timestamp")
    List<AuditLog> findByCorrelationId(@Param("correlationId") String correlationId);

    void deleteByTimestampBefore(Instant cutoff);

    long countByActionAndOutcomeAndTimestampAfter(String action, AuditLog.Outcome outcome, Instant since);
}
