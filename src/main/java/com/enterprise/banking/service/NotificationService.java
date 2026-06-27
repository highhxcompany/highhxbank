package com.enterprise.banking.service;

import com.enterprise.banking.model.Transaction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    private static final String TOPIC_TRANSACTIONS = "banking.notifications.transactions";
    private static final String TOPIC_ALERTS = "banking.notifications.alerts";
    private static final String TOPIC_COMPLIANCE = "banking.notifications.compliance";

    @Async
    public void notifyTransactionComplete(Transaction transaction) {
        try {
            Map<String, Object> payload = Map.of(
                    "type", "TRANSACTION_COMPLETE",
                    "referenceNumber", transaction.getReferenceNumber(),
                    "amount", transaction.getAmount(),
                    "currency", transaction.getCurrency(),
                    "status", transaction.getStatus().name(),
                    "timestamp", transaction.getProcessedAt() != null ? transaction.getProcessedAt().toString() : ""
            );
            kafkaTemplate.send(TOPIC_TRANSACTIONS, transaction.getReferenceNumber(), payload);
        } catch (Exception e) {
            log.error("Failed to send transaction notification: {}", transaction.getReferenceNumber(), e);
        }
    }

    @Async
    public void notifyComplianceTeam(Transaction transaction) {
        try {
            Map<String, Object> payload = Map.of(
                    "type", "COMPLIANCE_REVIEW_REQUIRED",
                    "referenceNumber", transaction.getReferenceNumber(),
                    "amount", transaction.getAmount(),
                    "currency", transaction.getCurrency(),
                    "fraudScore", transaction.getFraudScore() != null ? transaction.getFraudScore() : 0.0,
                    "amlFlagged", transaction.isAmlFlagged()
            );
            kafkaTemplate.send(TOPIC_COMPLIANCE, transaction.getReferenceNumber(), payload);
        } catch (Exception e) {
            log.error("Failed to notify compliance team for transaction: {}", transaction.getReferenceNumber(), e);
        }
    }

    @Async
    public void sendAlert(String alertType, String entityId, Map<String, Object> details) {
        try {
            Map<String, Object> payload = Map.of(
                    "type", alertType,
                    "entityId", entityId,
                    "details", details
            );
            kafkaTemplate.send(TOPIC_ALERTS, entityId, payload);
        } catch (Exception e) {
            log.error("Failed to send alert: {} for entity: {}", alertType, entityId, e);
        }
    }
}
