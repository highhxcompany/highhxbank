package com.enterprise.banking.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "fraud_alerts", indexes = {
        @Index(name = "idx_fraud_alert_transaction", columnList = "transaction_id"),
        @Index(name = "idx_fraud_alert_account", columnList = "account_id"),
        @Index(name = "idx_fraud_alert_status", columnList = "status"),
        @Index(name = "idx_fraud_alert_severity", columnList = "severity")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FraudAlert extends BaseEntity {

    @Column(name = "transaction_id")
    private UUID transactionId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private AlertStatus status = AlertStatus.OPEN;

    @Column(name = "fraud_score", nullable = false)
    private Double fraudScore;

    @Column(name = "rule_triggered", length = 200)
    private String ruleTriggered;

    @Column(name = "description", nullable = false, length = 1000)
    private String description;

    @Column(name = "amount", precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "geolocation", length = 100)
    private String geolocation;

    @Column(name = "device_fingerprint", length = 255)
    private String deviceFingerprint;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_notes", length = 1000)
    private String resolutionNotes;

    @Column(name = "false_positive", nullable = false)
    @Builder.Default
    private boolean falsePositive = false;

    @Column(name = "reported_to_authorities", nullable = false)
    @Builder.Default
    private boolean reportedToAuthorities = false;

    @Column(name = "case_number", length = 50)
    private String caseNumber;

    @ElementCollection
    @CollectionTable(name = "fraud_alert_metadata", joinColumns = @JoinColumn(name = "fraud_alert_id"))
    @MapKeyColumn(name = "meta_key")
    @Column(name = "meta_value", length = 500)
    @Builder.Default
    private Map<String, String> metadata = new HashMap<>();

    public enum Severity {
        LOW, MEDIUM, HIGH, CRITICAL
    }

    public enum AlertStatus {
        OPEN, UNDER_INVESTIGATION, RESOLVED, ESCALATED, CLOSED
    }
}
