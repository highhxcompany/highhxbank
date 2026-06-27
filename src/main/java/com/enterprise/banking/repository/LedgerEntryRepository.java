package com.enterprise.banking.repository;

import com.enterprise.banking.model.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findByTransactionIdOrderByCreatedAt(UUID transactionId);

    Page<LedgerEntry> findByAccountIdOrderByEntryDateDesc(UUID accountId, Pageable pageable);

    @Query("SELECT l FROM LedgerEntry l WHERE l.accountId = :accountId AND l.entryDate BETWEEN :from AND :to ORDER BY l.entryDate")
    List<LedgerEntry> findByAccountAndDateRange(@Param("accountId") UUID accountId,
                                                 @Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT COALESCE(SUM(CASE WHEN l.entryType = 'CREDIT' THEN l.amount ELSE -l.amount END), 0) FROM LedgerEntry l WHERE l.accountId = :accountId AND l.period = :period")
    Optional<BigDecimal> getNetPositionForPeriod(@Param("accountId") UUID accountId, @Param("period") String period);

    @Query("SELECT l FROM LedgerEntry l WHERE l.glCode = :glCode AND l.period = :period")
    List<LedgerEntry> findByGlCodeAndPeriod(@Param("glCode") String glCode, @Param("period") String period);

    @Query("SELECT COALESCE(SUM(CASE WHEN l.entryType = 'CREDIT' THEN l.amount ELSE -l.amount END), 0) FROM LedgerEntry l WHERE l.glCode = :glCode AND l.period = :period")
    Optional<BigDecimal> getGlBalance(@Param("glCode") String glCode, @Param("period") String period);
}
