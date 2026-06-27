package com.enterprise.banking.repository;

import com.enterprise.banking.model.FraudAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface FraudAlertRepository extends JpaRepository<FraudAlert, UUID> {

    Page<FraudAlert> findByStatusOrderByCreatedAtDesc(FraudAlert.AlertStatus status, Pageable pageable);

    List<FraudAlert> findByAccountIdAndCreatedAtAfter(UUID accountId, Instant since);

    Page<FraudAlert> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @Query("SELECT f FROM FraudAlert f WHERE f.severity IN ('HIGH', 'CRITICAL') AND f.status = 'OPEN' ORDER BY f.fraudScore DESC")
    List<FraudAlert> findHighPriorityAlerts();

    long countByAccountIdAndStatusAndCreatedAtAfter(UUID accountId, FraudAlert.AlertStatus status, Instant since);

    @Query("SELECT COUNT(f) FROM FraudAlert f WHERE f.userId = :userId AND f.falsePositive = false AND f.createdAt > :since")
    long countConfirmedFraudForUser(@Param("userId") UUID userId, @Param("since") Instant since);
}
