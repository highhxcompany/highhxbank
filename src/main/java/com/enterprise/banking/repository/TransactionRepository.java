package com.enterprise.banking.repository;

import com.enterprise.banking.model.Transaction;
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
public interface TransactionRepository extends JpaRepository<Transaction, UUID>, JpaSpecificationExecutor<Transaction> {

    Optional<Transaction> findByReferenceNumber(String referenceNumber);

    Optional<Transaction> findByCorrelationId(String correlationId);

    Page<Transaction> findBySourceAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    Page<Transaction> findByDestinationAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    @Query("SELECT t FROM Transaction t WHERE (t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId) ORDER BY t.createdAt DESC")
    Page<Transaction> findAllByAccountId(@Param("accountId") UUID accountId, Pageable pageable);

    @Query("SELECT t FROM Transaction t WHERE (t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId) AND t.createdAt BETWEEN :from AND :to ORDER BY t.createdAt DESC")
    List<Transaction> findByAccountIdAndDateRange(@Param("accountId") UUID accountId,
                                                   @Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT COUNT(t) FROM Transaction t WHERE t.sourceAccount.id = :accountId AND t.createdAt > :since AND t.status NOT IN ('FAILED', 'CANCELLED', 'REVERSED')")
    long countTransactionsSince(@Param("accountId") UUID accountId, @Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM Transaction t WHERE t.sourceAccount.id = :accountId AND t.createdAt > :since AND t.status = 'COMPLETED'")
    BigDecimal sumAmountSince(@Param("accountId") UUID accountId, @Param("since") Instant since);

    @Query("SELECT t FROM Transaction t WHERE t.status = 'PENDING' AND t.createdAt < :cutoff")
    List<Transaction> findStaleTransactions(@Param("cutoff") Instant cutoff);

    @Query("SELECT t FROM Transaction t WHERE t.amlFlagged = true AND t.status = 'COMPLETED' ORDER BY t.createdAt DESC")
    Page<Transaction> findAmlFlaggedTransactions(Pageable pageable);

    @Query("SELECT t FROM Transaction t WHERE t.fraudScore > :threshold ORDER BY t.fraudScore DESC")
    List<Transaction> findHighFraudScoreTransactions(@Param("threshold") Double threshold);

    @Query("SELECT t FROM Transaction t WHERE t.batchId = :batchId ORDER BY t.createdAt")
    List<Transaction> findByBatchId(@Param("batchId") String batchId);

    @Query("SELECT t FROM Transaction t WHERE t.requiresApproval = true AND t.status = 'PENDING_APPROVAL'")
    List<Transaction> findPendingApprovals();

    @Modifying
    @Query("UPDATE Transaction t SET t.status = :status, t.processedAt = :processedAt WHERE t.id = :id")
    int updateStatus(@Param("id") UUID id, @Param("status") Transaction.TransactionStatus status,
                     @Param("processedAt") Instant processedAt);

    @Modifying
    @Query("UPDATE Transaction t SET t.ledgerPosted = true WHERE t.id = :id")
    int markLedgerPosted(@Param("id") UUID id);

    @Query("SELECT SUM(t.amount) FROM Transaction t WHERE t.transactionType = :type AND t.status = 'COMPLETED' AND t.createdAt BETWEEN :from AND :to")
    Optional<BigDecimal> sumByTypeAndPeriod(@Param("type") Transaction.TransactionType type,
                                             @Param("from") Instant from, @Param("to") Instant to);

    boolean existsByReferenceNumber(String referenceNumber);

    boolean existsByCorrelationId(String correlationId);

    @Query("SELECT t FROM Transaction t WHERE t.sourceAccount.id = :accountId AND t.createdAt > :since ORDER BY t.createdAt DESC")
    List<Transaction> findRecentOutgoing(@Param("accountId") UUID accountId, @Param("since") Instant since);
}
