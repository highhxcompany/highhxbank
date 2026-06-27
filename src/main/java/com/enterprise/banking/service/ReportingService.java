package com.enterprise.banking.service;

import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.LedgerEntryRepository;
import com.enterprise.banking.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ReportingService {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final LedgerService ledgerService;

    private static final DateTimeFormatter PERIOD_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

    public Map<String, Object> generateAccountStatement(UUID accountId, Instant from, Instant to) {
        var transactions = transactionRepository.findByAccountIdAndDateRange(accountId, from, to);
        var account = accountRepository.findById(accountId).orElseThrow();

        BigDecimal totalCredits = transactions.stream()
                .filter(t -> t.getDestinationAccount() != null &&
                        t.getDestinationAccount().getId().equals(accountId))
                .filter(t -> Transaction.TransactionStatus.COMPLETED.equals(t.getStatus()))
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalDebits = transactions.stream()
                .filter(t -> t.getSourceAccount() != null &&
                        t.getSourceAccount().getId().equals(accountId))
                .filter(t -> Transaction.TransactionStatus.COMPLETED.equals(t.getStatus()))
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> statement = new HashMap<>();
        statement.put("accountNumber", account.getAccountNumber());
        statement.put("accountType", account.getAccountType());
        statement.put("currency", account.getCurrency());
        statement.put("currentBalance", account.getBalance());
        statement.put("availableBalance", account.getAvailableBalance());
        statement.put("totalCredits", totalCredits);
        statement.put("totalDebits", totalDebits);
        statement.put("netChange", totalCredits.subtract(totalDebits));
        statement.put("transactionCount", transactions.size());
        statement.put("transactions", transactions);
        statement.put("from", from);
        statement.put("to", to);
        statement.put("generatedAt", Instant.now());
        return statement;
    }

    public Map<String, Object> generateTrialBalance(String period) {
        Map<String, BigDecimal> glBalances = new HashMap<>();
        String[] glCodes = {"1001", "2001", "4001", "4101", "5001", "9001"};
        String[] glNames = {"Cash/Clearing", "Deposits Liability", "Interest Income",
                "Fee Income", "Interest Expense", "Suspense"};

        BigDecimal totalDebits = BigDecimal.ZERO;
        BigDecimal totalCredits = BigDecimal.ZERO;

        for (int i = 0; i < glCodes.length; i++) {
            BigDecimal balance = ledgerService.getGlBalance(glCodes[i], period);
            glBalances.put(glNames[i] + " (" + glCodes[i] + ")", balance);
            if (balance.compareTo(BigDecimal.ZERO) > 0) {
                totalCredits = totalCredits.add(balance);
            } else {
                totalDebits = totalDebits.add(balance.abs());
            }
        }

        Map<String, Object> trialBalance = new HashMap<>();
        trialBalance.put("period", period);
        trialBalance.put("glBalances", glBalances);
        trialBalance.put("totalDebits", totalDebits);
        trialBalance.put("totalCredits", totalCredits);
        trialBalance.put("isBalanced", totalDebits.compareTo(totalCredits) == 0);
        trialBalance.put("generatedAt", Instant.now());
        return trialBalance;
    }

    public Map<String, Object> generateTransactionVolumeSummary(Instant from, Instant to) {
        Map<String, Object> summary = new HashMap<>();
        for (Transaction.TransactionType type : Transaction.TransactionType.values()) {
            BigDecimal volume = transactionRepository.sumByTypeAndPeriod(type, from, to)
                    .orElse(BigDecimal.ZERO);
            summary.put(type.name(), volume);
        }
        summary.put("from", from);
        summary.put("to", to);
        summary.put("generatedAt", Instant.now());
        return summary;
    }

    public Map<String, Object> generateAmlReport(Instant from, Instant to) {
        var flaggedTransactions = transactionRepository.findAmlFlaggedTransactions(
                org.springframework.data.domain.PageRequest.of(0, 1000));

        BigDecimal totalFlaggedAmount = flaggedTransactions.getContent().stream()
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> report = new HashMap<>();
        report.put("totalFlaggedTransactions", flaggedTransactions.getTotalElements());
        report.put("totalFlaggedAmount", totalFlaggedAmount);
        report.put("transactions", flaggedTransactions.getContent());
        report.put("from", from);
        report.put("to", to);
        report.put("generatedAt", Instant.now());
        return report;
    }
}
