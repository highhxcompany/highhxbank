package com.enterprise.banking.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "interest_accruals", indexes = {
        @Index(name = "idx_interest_account", columnList = "account_id"),
        @Index(name = "idx_interest_period", columnList = "accrual_date"),
        @Index(name = "idx_interest_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterestAccrual extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(name = "accrual_date", nullable = false)
    private LocalDate accrualDate;

    @Column(name = "principal_balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal principalBalance;

    @Column(name = "interest_rate", nullable = false, precision = 10, scale = 6)
    private BigDecimal interestRate;

    @Column(name = "daily_accrual", nullable = false, precision = 19, scale = 8)
    private BigDecimal dailyAccrual;

    @Column(name = "cumulative_accrual", nullable = false, precision = 19, scale = 4)
    private BigDecimal cumulativeAccrual;

    @Column(name = "compounded_amount", precision = 19, scale = 4)
    private BigDecimal compoundedAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "compound_frequency", nullable = false)
    private CompoundFrequency compoundFrequency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private AccrualStatus status = AccrualStatus.ACCRUED;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "period", nullable = false, length = 7)
    private String period;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "transaction_id")
    private java.util.UUID transactionId;

    public enum CompoundFrequency {
        DAILY, WEEKLY, MONTHLY, QUARTERLY, SEMI_ANNUALLY, ANNUALLY, SIMPLE
    }

    public enum AccrualStatus {
        ACCRUED, POSTED, REVERSED, WAIVED
    }
}
