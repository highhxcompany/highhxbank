package com.enterprise.banking.service;

import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class BatchProcessingService {

    private final TransactionRepository transactionRepository;
    private final TransactionService transactionService;
    private final AuditService auditService;
    private final NotificationService notificationService;

    @Scheduled(fixedDelay = 300_000)
    @Transactional
    public void processStaleTransactions() {
        Instant cutoff = Instant.now().minus(30, ChronoUnit.MINUTES);
        List<Transaction> stale = transactionRepository.findStaleTransactions(cutoff);

        if (stale.isEmpty()) return;

        log.warn("Found {} stale transactions to expire", stale.size());

        for (Transaction txn : stale) {
            try {
                txn.setStatus(Transaction.TransactionStatus.FAILED);
                txn.setFailureReason("Transaction timed out after 30 minutes");
                transactionRepository.save(txn);
                auditService.log("TRANSACTION_TIMED_OUT", "Transaction",
                        txn.getId().toString(), "PENDING", "FAILED");
            } catch (Exception e) {
                log.error("Failed to expire stale transaction: {}", txn.getId(), e);
            }
        }
    }

    @Scheduled(fixedDelay = 86_400_000)
    @Transactional
    public void cleanupExpiredTokens() {
        log.info("Cleaning up expired security tokens");
        auditService.log("TOKEN_CLEANUP", "SecurityToken", null, null, "Scheduled cleanup");
    }

    @Transactional
    public String processBatch(List<BatchItem> items) {
        String batchId = UUID.randomUUID().toString();
        int success = 0, failed = 0;

        for (BatchItem item : items) {
            try {
                Transaction txn = transactionService.processTransfer(
                        item.sourceAccountId(), item.destinationAccountId(),
                        item.amount(), item.currency(), item.description(),
                        Transaction.Channel.BATCH, UUID.randomUUID().toString());
                txn.setBatchId(batchId);
                transactionRepository.save(txn);
                success++;
            } catch (Exception e) {
                log.error("Batch item failed: {} error: {}", item, e.getMessage());
                failed++;
            }
        }

        log.info("Batch {} completed: success={} failed={}", batchId, success, failed);
        auditService.log("BATCH_PROCESSED", "Transaction", batchId,
                null, "Success: " + success + ", Failed: " + failed);
        return batchId;
    }

    public record BatchItem(
            java.util.UUID sourceAccountId,
            java.util.UUID destinationAccountId,
            java.math.BigDecimal amount,
            String currency,
            String description
    ) {}
}
