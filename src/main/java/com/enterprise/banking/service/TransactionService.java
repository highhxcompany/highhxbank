package com.enterprise.banking.service;

import com.enterprise.banking.event.TransactionEvent;
import com.enterprise.banking.exception.*;
import com.enterprise.banking.model.Account;
import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.TransactionRepository;
import io.micrometer.core.annotation.Timed;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final FraudDetectionService fraudDetectionService;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final ComplianceService complianceService;
    private final LimitService limitService;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;
    private final NotificationService notificationService;

    @Transactional(isolation = Isolation.SERIALIZABLE)
    @Retryable(retryFor = {org.springframework.dao.OptimisticLockingFailureException.class},
            maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2))
    @Timed(value = "banking.transaction.process", description = "Transaction processing time")
    public Transaction processTransfer(UUID sourceAccountId, UUID destinationAccountId,
                                        BigDecimal amount, String currency, String description,
                                        Transaction.Channel channel, String correlationId) {
        if (transactionRepository.existsByCorrelationId(correlationId)) {
            log.warn("Duplicate transaction detected, correlationId: {}", correlationId);
            return transactionRepository.findByCorrelationId(correlationId)
                    .orElseThrow(() -> new SystemException("Idempotency lookup failed"));
        }

        Account sourceAccount = accountRepository.findByIdForUpdate(sourceAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Source account not found"));

        Account destAccount = accountRepository.findByIdForUpdate(destinationAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Destination account not found"));

        validateTransfer(sourceAccount, destAccount, amount, currency);

        limitService.validateTransactionLimits(sourceAccount, amount);

        Transaction txn = Transaction.builder()
                .referenceNumber(UUID.randomUUID().toString())
                .correlationId(correlationId)
                .sourceAccount(sourceAccount)
                .destinationAccount(destAccount)
                .sourceAccountNumber(sourceAccount.getAccountNumber())
                .destinationAccountNumber(destAccount.getAccountNumber())
                .transactionType(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.PROCESSING)
                .amount(amount)
                .currency(currency)
                .description(description)
                .channel(channel)
                .valueDate(Instant.now())
                .feeAmount(calculateFee(amount, sourceAccount.getAccountType()))
                .build();

        Transaction savedTxn = transactionRepository.save(txn);

        double fraudScore = fraudDetectionService.assess(savedTxn, sourceAccount);
        savedTxn.setFraudScore(fraudScore);

        if (fraudScore >= 0.95) {
            savedTxn.setFraudFlag(Transaction.FraudFlag.CONFIRMED_FRAUD);
            savedTxn.setStatus(Transaction.TransactionStatus.FAILED);
            savedTxn.setFailureReason("High fraud score: " + fraudScore);
            transactionRepository.save(savedTxn);
            fraudDetectionService.createAlert(savedTxn, sourceAccount, fraudScore);
            throw new FraudException("Transaction blocked due to fraud detection");
        }

        if (fraudScore >= 0.75) {
            savedTxn.setFraudFlag(Transaction.FraudFlag.SUSPICIOUS);
            if (amount.compareTo(new BigDecimal("10000")) > 0) {
                savedTxn.setRequiresApproval(true);
                savedTxn.setStatus(Transaction.TransactionStatus.PENDING_APPROVAL);
                transactionRepository.save(savedTxn);
                notificationService.notifyComplianceTeam(savedTxn);
                return savedTxn;
            }
        }

        complianceService.checkAml(savedTxn);

        debitAccount(sourceAccount, amount.add(savedTxn.getFeeAmount()));
        creditAccount(destAccount, amount);

        savedTxn.setStatus(Transaction.TransactionStatus.COMPLETED);
        savedTxn.setProcessedAt(Instant.now());
        savedTxn.setSettlementDate(Instant.now());
        transactionRepository.save(savedTxn);

        ledgerService.postTransaction(savedTxn);

        sourceAccount.setLastTransactionAt(Instant.now());
        destAccount.setLastTransactionAt(Instant.now());
        accountRepository.save(sourceAccount);
        accountRepository.save(destAccount);

        meterRegistry.counter("banking.transactions.completed", "type", "TRANSFER").increment();
        meterRegistry.summary("banking.transaction.amount").record(amount.doubleValue());

        eventPublisher.publishEvent(new TransactionEvent(TransactionEvent.EventType.COMPLETED, savedTxn));
        auditService.log("TRANSACTION_COMPLETED", "Transaction", savedTxn.getId().toString(), null, savedTxn);
        notificationService.notifyTransactionComplete(savedTxn);

        log.info("Transfer completed: {} amount: {} {} from: {} to: {}",
                savedTxn.getReferenceNumber(), amount, currency,
                sourceAccount.getAccountNumber(), destAccount.getAccountNumber());

        return savedTxn;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    @Timed(value = "banking.transaction.deposit")
    public Transaction processDeposit(UUID accountId, BigDecimal amount, String currency,
                                       String description, Transaction.Channel channel) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        if (!account.isActive()) {
            throw new BusinessException("Account is not active for deposits");
        }

        if (!currency.equals(account.getCurrency())) {
            throw new BusinessException("Currency mismatch");
        }

        Transaction txn = Transaction.builder()
                .referenceNumber(UUID.randomUUID().toString())
                .correlationId(UUID.randomUUID().toString())
                .destinationAccount(account)
                .destinationAccountNumber(account.getAccountNumber())
                .transactionType(Transaction.TransactionType.DEPOSIT)
                .status(Transaction.TransactionStatus.PROCESSING)
                .amount(amount)
                .currency(currency)
                .description(description)
                .channel(channel)
                .valueDate(Instant.now())
                .feeAmount(BigDecimal.ZERO)
                .build();

        Transaction saved = transactionRepository.save(txn);

        complianceService.checkAml(saved);

        creditAccount(account, amount);
        account.setLastTransactionAt(Instant.now());
        accountRepository.save(account);

        saved.setStatus(Transaction.TransactionStatus.COMPLETED);
        saved.setProcessedAt(Instant.now());
        transactionRepository.save(saved);

        ledgerService.postTransaction(saved);

        eventPublisher.publishEvent(new TransactionEvent(TransactionEvent.EventType.COMPLETED, saved));
        notificationService.notifyTransactionComplete(saved);

        return saved;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    @Timed(value = "banking.transaction.withdrawal")
    public Transaction processWithdrawal(UUID accountId, BigDecimal amount, String currency,
                                          String description, Transaction.Channel channel) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        if (!account.isActive()) {
            throw new BusinessException("Account is not active");
        }

        limitService.validateTransactionLimits(account, amount);

        if (!account.hasSufficientFunds(amount)) {
            if (account.getOverdraftLimit().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal overdraftNeeded = amount.subtract(account.getAvailableBalance());
                if (overdraftNeeded.compareTo(account.getOverdraftLimit()) > 0) {
                    throw new InsufficientFundsException("Insufficient funds including overdraft limit");
                }
            } else {
                throw new InsufficientFundsException("Insufficient funds");
            }
        }

        BigDecimal fee = calculateWithdrawalFee(amount, channel);

        Transaction txn = Transaction.builder()
                .referenceNumber(UUID.randomUUID().toString())
                .correlationId(UUID.randomUUID().toString())
                .sourceAccount(account)
                .sourceAccountNumber(account.getAccountNumber())
                .transactionType(Transaction.TransactionType.WITHDRAWAL)
                .status(Transaction.TransactionStatus.PROCESSING)
                .amount(amount)
                .currency(currency)
                .description(description)
                .channel(channel)
                .valueDate(Instant.now())
                .feeAmount(fee)
                .build();

        Transaction saved = transactionRepository.save(txn);

        double fraudScore = fraudDetectionService.assess(saved, account);
        saved.setFraudScore(fraudScore);

        if (fraudScore >= 0.90) {
            saved.setStatus(Transaction.TransactionStatus.FAILED);
            saved.setFailureReason("Fraud risk too high");
            transactionRepository.save(saved);
            fraudDetectionService.createAlert(saved, account, fraudScore);
            throw new FraudException("Withdrawal blocked due to fraud risk");
        }

        debitAccount(account, amount.add(fee));
        account.setLastTransactionAt(Instant.now());
        accountRepository.save(account);

        saved.setStatus(Transaction.TransactionStatus.COMPLETED);
        saved.setProcessedAt(Instant.now());
        transactionRepository.save(saved);

        ledgerService.postTransaction(saved);

        eventPublisher.publishEvent(new TransactionEvent(TransactionEvent.EventType.COMPLETED, saved));
        notificationService.notifyTransactionComplete(saved);

        return saved;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public Transaction reverseTransaction(UUID transactionId, String reason) {
        Transaction original = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));

        if (!Transaction.TransactionStatus.COMPLETED.equals(original.getStatus())) {
            throw new BusinessException("Only completed transactions can be reversed");
        }

        if (original.getParentTransactionId() != null) {
            throw new BusinessException("Cannot reverse a reversal transaction");
        }

        Transaction reversal = Transaction.builder()
                .referenceNumber(UUID.randomUUID().toString())
                .correlationId(UUID.randomUUID().toString())
                .parentTransactionId(original.getId())
                .transactionType(Transaction.TransactionType.REVERSAL)
                .status(Transaction.TransactionStatus.PROCESSING)
                .amount(original.getAmount())
                .currency(original.getCurrency())
                .description("Reversal of: " + original.getReferenceNumber() + " - " + reason)
                .channel(Transaction.Channel.INTERNAL)
                .valueDate(Instant.now())
                .feeAmount(BigDecimal.ZERO)
                .build();

        if (original.getSourceAccount() != null && original.getDestinationAccount() != null) {
            Account sourceAccount = accountRepository.findByIdForUpdate(original.getSourceAccount().getId()).orElseThrow();
            Account destAccount = accountRepository.findByIdForUpdate(original.getDestinationAccount().getId()).orElseThrow();

            reversal.setSourceAccount(destAccount);
            reversal.setDestinationAccount(sourceAccount);
            reversal.setSourceAccountNumber(destAccount.getAccountNumber());
            reversal.setDestinationAccountNumber(sourceAccount.getAccountNumber());

            debitAccount(destAccount, original.getAmount());
            creditAccount(sourceAccount, original.getAmount());

            if (original.getFeeAmount().compareTo(BigDecimal.ZERO) > 0) {
                creditAccount(sourceAccount, original.getFeeAmount());
            }

            accountRepository.save(sourceAccount);
            accountRepository.save(destAccount);
        }

        Transaction savedReversal = transactionRepository.save(reversal);

        original.setStatus(Transaction.TransactionStatus.REVERSED);
        original.setReversedAt(Instant.now());
        transactionRepository.save(original);

        savedReversal.setStatus(Transaction.TransactionStatus.COMPLETED);
        savedReversal.setProcessedAt(Instant.now());
        transactionRepository.save(savedReversal);

        ledgerService.postReversal(savedReversal, original);

        auditService.log("TRANSACTION_REVERSED", "Transaction", transactionId.toString(), null, reason);
        eventPublisher.publishEvent(new TransactionEvent(TransactionEvent.EventType.REVERSED, savedReversal));

        return savedReversal;
    }

    @Transactional
    public Transaction approveTransaction(UUID transactionId, UUID approverId) {
        Transaction txn = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));

        if (!Transaction.TransactionStatus.PENDING_APPROVAL.equals(txn.getStatus())) {
            throw new BusinessException("Transaction is not pending approval");
        }

        txn.setApproverId(approverId);
        txn.setStatus(Transaction.TransactionStatus.APPROVED);
        transactionRepository.save(txn);

        auditService.log("TRANSACTION_APPROVED", "Transaction", transactionId.toString(), "PENDING_APPROVAL", "APPROVED");
        return txn;
    }

    public Page<Transaction> findByAccount(UUID accountId, Pageable pageable) {
        return transactionRepository.findAllByAccountId(accountId, pageable);
    }

    public Transaction findByReferenceNumber(String ref) {
        return transactionRepository.findByReferenceNumber(ref)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + ref));
    }

    private void validateTransfer(Account source, Account dest, BigDecimal amount, String currency) {
        if (!source.isActive()) {
            throw new BusinessException("Source account is not active");
        }
        if (!dest.isActive()) {
            throw new BusinessException("Destination account is not active");
        }
        if (!currency.equals(source.getCurrency())) {
            throw new BusinessException("Currency does not match source account currency");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("Transfer amount must be positive");
        }
        if (!source.hasSufficientFunds(amount)) {
            throw new InsufficientFundsException("Insufficient available balance");
        }
        if (source.getId().equals(dest.getId())) {
            throw new BusinessException("Cannot transfer to same account");
        }
    }

    private void debitAccount(Account account, BigDecimal amount) {
        account.setBalance(account.getBalance().subtract(amount));
        account.setAvailableBalance(account.getAvailableBalance().subtract(amount));
    }

    private void creditAccount(Account account, BigDecimal amount) {
        account.setBalance(account.getBalance().add(amount));
        account.setAvailableBalance(account.getAvailableBalance().add(amount));
    }

    private BigDecimal calculateFee(BigDecimal amount, Account.AccountType accountType) {
        return switch (accountType) {
            case CHECKING -> amount.multiply(new BigDecimal("0.001"));
            case SAVINGS -> amount.multiply(new BigDecimal("0.002"));
            default -> BigDecimal.ZERO;
        };
    }

    private BigDecimal calculateWithdrawalFee(BigDecimal amount, Transaction.Channel channel) {
        return switch (channel) {
            case ATM -> new BigDecimal("2.50");
            case BRANCH -> BigDecimal.ZERO;
            default -> BigDecimal.ZERO;
        };
    }
}
