package com.enterprise.banking.service;

import com.enterprise.banking.exception.LedgerException;
import com.enterprise.banking.model.LedgerEntry;
import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;

    private static final DateTimeFormatter PERIOD_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final String GL_CASH = "1001";
    private static final String GL_DEPOSITS_LIABILITY = "2001";
    private static final String GL_INTEREST_EXPENSE = "5001";
    private static final String GL_INTEREST_INCOME = "4001";
    private static final String GL_FEE_INCOME = "4101";
    private static final String GL_SUSPENSE = "9001";

    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> postTransaction(Transaction transaction) {
        List<LedgerEntry> entries = new ArrayList<>();
        String period = YearMonth.now().format(PERIOD_FORMATTER);
        String batchId = transaction.getReferenceNumber();

        switch (transaction.getTransactionType()) {
            case TRANSFER -> entries.addAll(postTransfer(transaction, period, batchId));
            case DEPOSIT -> entries.addAll(postDeposit(transaction, period, batchId));
            case WITHDRAWAL -> entries.addAll(postWithdrawal(transaction, period, batchId));
            case INTEREST_CREDIT -> entries.addAll(postInterestCredit(transaction, period, batchId));
            case FEE_CHARGE -> entries.addAll(postFee(transaction, period, batchId));
            default -> entries.addAll(postGeneric(transaction, period, batchId));
        }

        validateDoubleEntry(entries);
        List<LedgerEntry> saved = ledgerEntryRepository.saveAll(entries);

        log.debug("Posted {} ledger entries for transaction: {}", saved.size(), transaction.getReferenceNumber());
        return saved;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> postReversal(Transaction reversal, Transaction original) {
        List<LedgerEntry> originalEntries = ledgerEntryRepository.findByTransactionIdOrderByCreatedAt(original.getId());
        List<LedgerEntry> reversalEntries = new ArrayList<>();
        String period = YearMonth.now().format(PERIOD_FORMATTER);

        for (LedgerEntry orig : originalEntries) {
            LedgerEntry rev = LedgerEntry.builder()
                    .transactionId(reversal.getId())
                    .accountId(orig.getAccountId())
                    .accountNumber(orig.getAccountNumber())
                    .glCode(orig.getGlCode())
                    .glDescription("Reversal: " + orig.getGlDescription())
                    .entryType(orig.getEntryType() == LedgerEntry.EntryType.DEBIT
                            ? LedgerEntry.EntryType.CREDIT : LedgerEntry.EntryType.DEBIT)
                    .amount(orig.getAmount())
                    .currency(orig.getCurrency())
                    .entryDate(Instant.now())
                    .postingDate(Instant.now())
                    .period(period)
                    .description("Reversal of " + original.getReferenceNumber())
                    .referenceNumber(reversal.getReferenceNumber())
                    .batchId(reversal.getReferenceNumber())
                    .postedBy("SYSTEM")
                    .build();
            reversalEntries.add(rev);
        }

        validateDoubleEntry(reversalEntries);
        List<LedgerEntry> saved = ledgerEntryRepository.saveAll(reversalEntries);

        for (LedgerEntry origEntry : originalEntries) {
            origEntry.setReversed(true);
            origEntry.setReversalEntryId(saved.stream()
                    .filter(r -> r.getGlCode().equals(origEntry.getGlCode()))
                    .findFirst()
                    .map(LedgerEntry::getId)
                    .orElse(null));
        }
        ledgerEntryRepository.saveAll(originalEntries);

        return saved;
    }

    private List<LedgerEntry> postTransfer(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();
        if (txn.getSourceAccount() == null || txn.getDestinationAccount() == null) return entries;

        entries.add(buildEntry(txn, txn.getSourceAccount().getId(),
                txn.getSourceAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Deposits Liability", LedgerEntry.EntryType.DEBIT,
                txn.getAmount(), period, batchId));

        entries.add(buildEntry(txn, txn.getDestinationAccount().getId(),
                txn.getDestinationAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Deposits Liability", LedgerEntry.EntryType.CREDIT,
                txn.getAmount(), period, batchId));

        if (txn.getFeeAmount().compareTo(BigDecimal.ZERO) > 0) {
            entries.add(buildEntry(txn, txn.getSourceAccount().getId(),
                    txn.getSourceAccountNumber(), GL_FEE_INCOME,
                    "Transfer Fee", LedgerEntry.EntryType.DEBIT,
                    txn.getFeeAmount(), period, batchId));

            entries.add(buildSystemEntry(txn, GL_FEE_INCOME,
                    "Fee Income", LedgerEntry.EntryType.CREDIT,
                    txn.getFeeAmount(), period, batchId));
        }

        return entries;
    }

    private List<LedgerEntry> postDeposit(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();
        if (txn.getDestinationAccount() == null) return entries;

        entries.add(buildSystemEntry(txn, GL_CASH,
                "Cash/Clearing", LedgerEntry.EntryType.DEBIT,
                txn.getAmount(), period, batchId));

        entries.add(buildEntry(txn, txn.getDestinationAccount().getId(),
                txn.getDestinationAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Customer Deposit", LedgerEntry.EntryType.CREDIT,
                txn.getAmount(), period, batchId));

        return entries;
    }

    private List<LedgerEntry> postWithdrawal(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();
        if (txn.getSourceAccount() == null) return entries;

        entries.add(buildEntry(txn, txn.getSourceAccount().getId(),
                txn.getSourceAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Customer Withdrawal", LedgerEntry.EntryType.DEBIT,
                txn.getAmount(), period, batchId));

        entries.add(buildSystemEntry(txn, GL_CASH,
                "Cash/Clearing", LedgerEntry.EntryType.CREDIT,
                txn.getAmount(), period, batchId));

        return entries;
    }

    private List<LedgerEntry> postInterestCredit(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();
        if (txn.getDestinationAccount() == null) return entries;

        entries.add(buildSystemEntry(txn, GL_INTEREST_EXPENSE,
                "Interest Expense", LedgerEntry.EntryType.DEBIT,
                txn.getAmount(), period, batchId));

        entries.add(buildEntry(txn, txn.getDestinationAccount().getId(),
                txn.getDestinationAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Interest Credit", LedgerEntry.EntryType.CREDIT,
                txn.getAmount(), period, batchId));

        return entries;
    }

    private List<LedgerEntry> postFee(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();
        if (txn.getSourceAccount() == null) return entries;

        entries.add(buildEntry(txn, txn.getSourceAccount().getId(),
                txn.getSourceAccountNumber(), GL_DEPOSITS_LIABILITY,
                "Fee Charge", LedgerEntry.EntryType.DEBIT,
                txn.getFeeAmount(), period, batchId));

        entries.add(buildSystemEntry(txn, GL_FEE_INCOME,
                "Fee Income", LedgerEntry.EntryType.CREDIT,
                txn.getFeeAmount(), period, batchId));

        return entries;
    }

    private List<LedgerEntry> postGeneric(Transaction txn, String period, String batchId) {
        List<LedgerEntry> entries = new ArrayList<>();

        entries.add(buildSystemEntry(txn, GL_SUSPENSE,
                "Suspense - Debit", LedgerEntry.EntryType.DEBIT,
                txn.getAmount(), period, batchId));

        entries.add(buildSystemEntry(txn, GL_SUSPENSE,
                "Suspense - Credit", LedgerEntry.EntryType.CREDIT,
                txn.getAmount(), period, batchId));

        return entries;
    }

    private LedgerEntry buildEntry(Transaction txn, UUID accountId, String accountNumber,
                                    String glCode, String glDesc, LedgerEntry.EntryType entryType,
                                    BigDecimal amount, String period, String batchId) {
        return LedgerEntry.builder()
                .transactionId(txn.getId())
                .accountId(accountId)
                .accountNumber(accountNumber)
                .glCode(glCode)
                .glDescription(glDesc)
                .entryType(entryType)
                .amount(amount)
                .currency(txn.getCurrency())
                .entryDate(Instant.now())
                .postingDate(Instant.now())
                .period(period)
                .description(txn.getDescription())
                .referenceNumber(txn.getReferenceNumber())
                .batchId(batchId)
                .postedBy("SYSTEM")
                .build();
    }

    private LedgerEntry buildSystemEntry(Transaction txn, String glCode, String glDesc,
                                          LedgerEntry.EntryType entryType, BigDecimal amount,
                                          String period, String batchId) {
        return buildEntry(txn, UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "SYSTEM", glCode, glDesc, entryType, amount, period, batchId);
    }

    private void validateDoubleEntry(List<LedgerEntry> entries) {
        BigDecimal totalDebits = entries.stream()
                .filter(e -> LedgerEntry.EntryType.DEBIT.equals(e.getEntryType()))
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = entries.stream()
                .filter(e -> LedgerEntry.EntryType.CREDIT.equals(e.getEntryType()))
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalDebits.compareTo(totalCredits) != 0) {
            throw new LedgerException(String.format(
                    "Ledger imbalance: debits=%s credits=%s", totalDebits, totalCredits));
        }
    }

    public BigDecimal getGlBalance(String glCode, String period) {
        return ledgerEntryRepository.getGlBalance(glCode, period).orElse(BigDecimal.ZERO);
    }

    public List<LedgerEntry> getTransactionEntries(UUID transactionId) {
        return ledgerEntryRepository.findByTransactionIdOrderByCreatedAt(transactionId);
    }
}
