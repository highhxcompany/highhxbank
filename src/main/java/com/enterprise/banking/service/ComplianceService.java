package com.enterprise.banking.service;

import com.enterprise.banking.exception.ComplianceException;
import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.model.User;
import com.enterprise.banking.repository.TransactionRepository;
import com.enterprise.banking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ComplianceService {

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Value("${banking.compliance.aml.threshold:10000}")
    private BigDecimal amlThreshold;

    @Transactional(propagation = Propagation.MANDATORY)
    public void checkAml(Transaction transaction) {
        boolean flagged = false;
        StringBuilder reason = new StringBuilder();

        if (transaction.getAmount().compareTo(amlThreshold) >= 0) {
            flagged = true;
            reason.append("Amount exceeds AML threshold. ");
        }

        if (transaction.getSourceAccount() != null) {
            BigDecimal dailyTotal = transactionRepository.sumAmountSince(
                    transaction.getSourceAccount().getId(),
                    Instant.now().minus(24, ChronoUnit.HOURS));

            if (dailyTotal.add(transaction.getAmount()).compareTo(amlThreshold.multiply(new BigDecimal("3"))) > 0) {
                flagged = true;
                reason.append("Structuring pattern detected: high daily volume. ");
            }

            BigDecimal nearThreshold = amlThreshold.multiply(new BigDecimal("0.9"));
            if (transaction.getAmount().compareTo(nearThreshold) >= 0 &&
                    transaction.getAmount().compareTo(amlThreshold) < 0) {
                flagged = true;
                reason.append("Possible structuring: amount just below reporting threshold. ");
            }
        }

        if (flagged) {
            transaction.setAmlFlagged(true);
            log.warn("AML flag raised for transaction: {} reason: {}", transaction.getReferenceNumber(), reason);
            auditService.logCritical("AML_FLAG_RAISED", "Transaction",
                    transaction.getId() != null ? transaction.getId().toString() : "PENDING",
                    reason.toString());
        }

        transaction.setComplianceChecked(true);
    }

    @Transactional
    public void updateKycStatus(UUID userId, User.KycStatus newStatus, String notes) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.enterprise.banking.exception.ResourceNotFoundException("User not found"));

        User.KycStatus oldStatus = user.getKycStatus();
        user.setKycStatus(newStatus);

        if (User.KycStatus.APPROVED.equals(newStatus) && !User.UserStatus.ACTIVE.equals(user.getStatus())) {
            user.setStatus(User.UserStatus.ACTIVE);
        }

        userRepository.save(user);
        auditService.log("KYC_STATUS_UPDATED", "User", userId.toString(), oldStatus.name(), newStatus.name());
        log.info("KYC status updated for user: {} from: {} to: {}", userId, oldStatus, newStatus);
    }

    @Transactional
    public void updateRiskScore(UUID userId, Double riskScore) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.enterprise.banking.exception.ResourceNotFoundException("User not found"));

        Double oldScore = user.getRiskScore();
        user.setRiskScore(riskScore);
        userRepository.save(user);

        if (riskScore > 0.8) {
            auditService.logCritical("HIGH_RISK_USER_DETECTED", "User", userId.toString(),
                    "Risk score elevated to: " + riskScore);
        }
    }

    public boolean isHighRisk(UUID userId) {
        return userRepository.findById(userId)
                .map(u -> u.getRiskScore() != null && u.getRiskScore() > 0.7)
                .orElse(false);
    }
}
