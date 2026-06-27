package com.enterprise.banking.service;

import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.FraudAlertRepository;
import com.enterprise.banking.repository.TransactionRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class FraudDetectionService {

    private final TransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final MeterRegistry meterRegistry;
    private final AuditService auditService;

    @Value("${banking.fraud.velocity-check.max-transactions-per-hour:50}")
    private int maxTransactionsPerHour;

    @Value("${banking.fraud.velocity-check.max-amount-per-day:100000}")
    private BigDecimal maxAmountPerDay;

    @Value("${banking.fraud.ml-model.threshold:0.75}")
    private double fraudThreshold;

    public double assess(Transaction transaction, Account account) {
        List<FraudSignal> signals = new ArrayList<>();

        signals.add(checkVelocity(transaction, account));
        signals.add(checkAmountAnomaly(transaction, account));
        signals.add(checkGeolocation(transaction, account));
        signals.add(checkTimePattern(transaction));
        signals.add(checkDeviceFingerprint(transaction, account));
        signals.add(checkHighRiskCountry(transaction));
        signals.add(checkRoundAmount(transaction));
        signals.add(checkNewBeneficiary(transaction, account));
        signals.add(checkAccountAge(account));
        signals.add(checkRecentFraudHistory(account));

        double compositeScore = computeWeightedScore(signals);

        meterRegistry.summary("banking.fraud.score").record(compositeScore);

        if (compositeScore >= fraudThreshold) {
            meterRegistry.counter("banking.fraud.alerts.triggered").increment();
            log.warn("High fraud score {} for transaction {} account {}",
                    compositeScore, transaction.getReferenceNumber(), account.getAccountNumber());
        }

        return compositeScore;
    }

    private FraudSignal checkVelocity(Transaction transaction, Account account) {
        Instant oneHourAgo = Instant.now().minus(1, ChronoUnit.HOURS);
        long recentCount = transactionRepository.countTransactionsSince(account.getId(), oneHourAgo);

        double score = 0.0;
        if (recentCount > maxTransactionsPerHour) {
            score = Math.min(1.0, (double) recentCount / maxTransactionsPerHour);
        } else if (recentCount > maxTransactionsPerHour * 0.7) {
            score = 0.4;
        }

        return new FraudSignal("VELOCITY_CHECK", score, 0.25);
    }

    private FraudSignal checkAmountAnomaly(Transaction transaction, Account account) {
        Instant oneDayAgo = Instant.now().minus(24, ChronoUnit.HOURS);
        BigDecimal dailyTotal = transactionRepository.sumAmountSince(account.getId(), oneDayAgo);

        double score = 0.0;
        if (dailyTotal.add(transaction.getAmount()).compareTo(maxAmountPerDay) > 0) {
            score = 0.7;
        }

        BigDecimal averageBalance = account.getBalance();
        if (averageBalance.compareTo(BigDecimal.ZERO) > 0) {
            double ratio = transaction.getAmount().divide(averageBalance, 4, java.math.RoundingMode.HALF_UP).doubleValue();
            if (ratio > 0.9) {
                score = Math.max(score, 0.8);
            } else if (ratio > 0.7) {
                score = Math.max(score, 0.5);
            }
        }

        return new FraudSignal("AMOUNT_ANOMALY", score, 0.20);
    }

    private FraudSignal checkGeolocation(Transaction transaction, Account account) {
        double score = 0.0;
        if (transaction.getGeolocation() != null && account.getUser() != null) {
            String userCountry = account.getUser().getCountry();
            if (userCountry != null && transaction.getGeolocation().contains("country")
                    && !transaction.getGeolocation().contains(userCountry)) {
                score = 0.6;
            }
        }
        return new FraudSignal("GEOLOCATION", score, 0.15);
    }

    private FraudSignal checkTimePattern(Transaction transaction) {
        int hour = java.time.ZonedDateTime.now().getHour();
        double score = 0.0;
        if (hour >= 0 && hour <= 4) {
            score = 0.3;
        }
        return new FraudSignal("TIME_PATTERN", score, 0.05);
    }

    private FraudSignal checkDeviceFingerprint(Transaction transaction, Account account) {
        double score = 0.0;
        if (transaction.getDeviceFingerprint() != null) {
            List<Transaction> recentTxns = transactionRepository.findRecentOutgoing(
                    account.getId(), Instant.now().minus(30, ChronoUnit.DAYS));
            boolean knownDevice = recentTxns.stream()
                    .anyMatch(t -> transaction.getDeviceFingerprint().equals(t.getDeviceFingerprint()));
            if (!knownDevice) {
                score = 0.4;
            }
        }
        return new FraudSignal("DEVICE_FINGERPRINT", score, 0.15);
    }

    private FraudSignal checkHighRiskCountry(Transaction transaction) {
        Set<String> highRiskCountries = Set.of("KP", "IR", "SY", "CU", "SD");
        double score = 0.0;
        if (transaction.getGeolocation() != null) {
            boolean isHighRisk = highRiskCountries.stream()
                    .anyMatch(c -> transaction.getGeolocation().contains(c));
            if (isHighRisk) {
                score = 0.9;
            }
        }
        return new FraudSignal("HIGH_RISK_COUNTRY", score, 0.10);
    }

    private FraudSignal checkRoundAmount(Transaction transaction) {
        BigDecimal amount = transaction.getAmount();
        BigDecimal remainder = amount.remainder(new BigDecimal("1000"));
        double score = remainder.compareTo(BigDecimal.ZERO) == 0 && amount.compareTo(new BigDecimal("5000")) >= 0 ? 0.2 : 0.0;
        return new FraudSignal("ROUND_AMOUNT", score, 0.03);
    }

    private FraudSignal checkNewBeneficiary(Transaction transaction, Account account) {
        double score = 0.0;
        if (transaction.getDestinationAccount() != null) {
            UUID destId = transaction.getDestinationAccount().getId();
            List<Transaction> history = transactionRepository.findRecentOutgoing(
                    account.getId(), Instant.now().minus(90, ChronoUnit.DAYS));
            boolean knownBeneficiary = history.stream()
                    .anyMatch(t -> t.getDestinationAccount() != null &&
                            destId.equals(t.getDestinationAccount().getId()));
            if (!knownBeneficiary && transaction.getAmount().compareTo(new BigDecimal("1000")) > 0) {
                score = 0.35;
            }
        }
        return new FraudSignal("NEW_BENEFICIARY", score, 0.05);
    }

    private FraudSignal checkAccountAge(Account account) {
        double score = 0.0;
        if (account.getOpenedAt() != null) {
            long daysSinceOpen = ChronoUnit.DAYS.between(
                    account.getOpenedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate(),
                    java.time.LocalDate.now());
            if (daysSinceOpen < 30) {
                score = 0.5;
            } else if (daysSinceOpen < 90) {
                score = 0.2;
            }
        }
        return new FraudSignal("ACCOUNT_AGE", score, 0.02);
    }

    private FraudSignal checkRecentFraudHistory(Account account) {
        Instant ninetyDaysAgo = Instant.now().minus(90, ChronoUnit.DAYS);
        long fraudCount = fraudAlertRepository.countByAccountIdAndStatusAndCreatedAtAfter(
                account.getId(), FraudAlert.AlertStatus.RESOLVED, ninetyDaysAgo);
        double score = fraudCount > 0 ? Math.min(1.0, fraudCount * 0.4) : 0.0;
        return new FraudSignal("FRAUD_HISTORY", score, 0.10);
    }

    private double computeWeightedScore(List<FraudSignal> signals) {
        double totalWeight = signals.stream().mapToDouble(FraudSignal::weight).sum();
        double weightedSum = signals.stream().mapToDouble(s -> s.score() * s.weight()).sum();
        return totalWeight > 0 ? Math.min(1.0, weightedSum / totalWeight * signals.size() / signals.stream().filter(s -> s.score() > 0).count()) : 0.0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public FraudAlert createAlert(Transaction transaction, Account account, double fraudScore) {
        FraudAlert.Severity severity = fraudScore >= 0.95 ? FraudAlert.Severity.CRITICAL
                : fraudScore >= 0.85 ? FraudAlert.Severity.HIGH
                : fraudScore >= 0.75 ? FraudAlert.Severity.MEDIUM
                : FraudAlert.Severity.LOW;

        FraudAlert alert = FraudAlert.builder()
                .transactionId(transaction.getId())
                .accountId(account.getId())
                .userId(account.getUser().getId())
                .severity(severity)
                .status(FraudAlert.AlertStatus.OPEN)
                .fraudScore(fraudScore)
                .description("Fraud detected on transaction: " + transaction.getReferenceNumber())
                .amount(transaction.getAmount())
                .currency(transaction.getCurrency())
                .ipAddress(transaction.getIpAddress())
                .geolocation(transaction.getGeolocation())
                .deviceFingerprint(transaction.getDeviceFingerprint())
                .caseNumber("FRAUD-" + System.currentTimeMillis())
                .build();

        FraudAlert saved = fraudAlertRepository.save(alert);
        auditService.log("FRAUD_ALERT_CREATED", "FraudAlert", saved.getId().toString(), null, saved);
        log.warn("Fraud alert created: {} severity: {} score: {}", saved.getCaseNumber(), severity, fraudScore);

        return saved;
    }

    public List<FraudAlert> findHighPriorityAlerts() {
        return fraudAlertRepository.findHighPriorityAlerts();
    }

    @Transactional
    public FraudAlert resolveAlert(UUID alertId, UUID resolvedBy, String notes, boolean falsePositive) {
        FraudAlert alert = fraudAlertRepository.findById(alertId)
                .orElseThrow(() -> new com.enterprise.banking.exception.ResourceNotFoundException("Alert not found"));

        alert.setStatus(FraudAlert.AlertStatus.RESOLVED);
        alert.setResolvedBy(resolvedBy);
        alert.setResolvedAt(Instant.now());
        alert.setResolutionNotes(notes);
        alert.setFalsePositive(falsePositive);

        FraudAlert saved = fraudAlertRepository.save(alert);
        auditService.log("FRAUD_ALERT_RESOLVED", "FraudAlert", alertId.toString(), "OPEN", "RESOLVED");
        return saved;
    }

    private record FraudSignal(String name, double score, double weight) {}
}
