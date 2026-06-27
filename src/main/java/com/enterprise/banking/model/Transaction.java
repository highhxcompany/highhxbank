package com.enterprise.banking.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "transactions", indexes = {
        @Index(name = "idx_txn_reference", columnList = "reference_number", unique = true),
        @Index(name = "idx_txn_source_account", columnList = "source_account_id"),
        @Index(name = "idx_txn_dest_account", columnList = "destination_account_id"),
        @Index(name = "idx_txn_status", columnList = "status"),
        @Index(name = "idx_txn_created_at", columnList = "created_at"),
        @Index(name = "idx_txn_type", columnList = "transaction_type")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction extends BaseEntity {

    @Column(name = "reference_number", nullable = false, unique = true, length = 36)
    private String referenceNumber;

    @Column(name = "external_reference", length = 100)
    private String externalReference;

    @Column(name = "correlation_id", length = 36)
    private String correlationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private Account destinationAccount;

    @Column(name = "source_account_number", length = 20)
    private String sourceAccountNumber;

    @Column(name = "destination_account_number", length = 20)
    private String destinationAccountNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false)
    private TransactionType transactionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "exchange_rate", precision = 15, scale = 8)
    private BigDecimal exchangeRate;

    @Column(name = "base_currency_amount", precision = 19, scale = 4)
    private BigDecimal baseCurrencyAmount;

    @Column(name = "fee_amount", precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal feeAmount = BigDecimal.ZERO;

    @Column(name = "tax_amount", precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "narration", length = 1000)
    private String narration;

    @Column(name = "value_date")
    private Instant valueDate;

    @Column(name = "settlement_date")
    private Instant settlementDate;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "parent_transaction_id")
    private UUID parentTransactionId;

    @Column(name = "batch_id", length = 36)
    private String batchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel")
    private Channel channel;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "device_fingerprint", length = 255)
    private String deviceFingerprint;

    @Column(name = "geolocation", length = 100)
    private String geolocation;

    @Column(name = "fraud_score")
    private Double fraudScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "fraud_flag")
    @Builder.Default
    private FraudFlag fraudFlag = FraudFlag.NONE;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "ledger_posted", nullable = false)
    @Builder.Default
    private boolean ledgerPosted = false;

    @ElementCollection
    @CollectionTable(name = "transaction_metadata", joinColumns = @JoinColumn(name = "transaction_id"))
    @MapKeyColumn(name = "meta_key")
    @Column(name = "meta_value", length = 500)
    @Builder.Default
    private Map<String, String> metadata = new HashMap<>();

    @Column(name = "initiator_id")
    private UUID initiatorId;

    @Column(name = "approver_id")
    private UUID approverId;

    @Column(name = "requires_approval", nullable = false)
    @Builder.Default
    private boolean requiresApproval = false;

    @Column(name = "compliance_checked", nullable = false)
    @Builder.Default
    private boolean complianceChecked = false;

    @Column(name = "aml_flagged", nullable = false)
    @Builder.Default
    private boolean amlFlagged = false;

    public enum TransactionType {
        DEPOSIT, WITHDRAWAL, TRANSFER, PAYMENT, REFUND, REVERSAL,
        FEE_CHARGE, INTEREST_CREDIT, INTEREST_DEBIT, LOAN_DISBURSEMENT,
        LOAN_REPAYMENT, FOREX, WIRE_TRANSFER, ACH, SWIFT, SALARY_CREDIT,
        UTILITY_PAYMENT, TAX_PAYMENT, DIVIDEND, INVESTMENT
    }

    public enum TransactionStatus {
        PENDING, PROCESSING, COMPLETED, FAILED, REVERSED, CANCELLED,
        PENDING_APPROVAL, APPROVED, REJECTED, HELD, SETTLED
    }

    public enum Channel {
        MOBILE, WEB, ATM, BRANCH, API, SWIFT, ACH, POS,
        INTERNAL, BATCH, SCHEDULER
    }

    public enum FraudFlag {
        NONE, SUSPICIOUS, CONFIRMED_FRAUD, WHITELISTED, UNDER_REVIEW
    }
}
