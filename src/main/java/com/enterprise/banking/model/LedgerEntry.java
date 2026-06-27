package com.enterprise.banking.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries", indexes = {
        @Index(name = "idx_ledger_transaction", columnList = "transaction_id"),
        @Index(name = "idx_ledger_account", columnList = "account_id"),
        @Index(name = "idx_ledger_entry_date", columnList = "entry_date"),
        @Index(name = "idx_ledger_gl_code", columnList = "gl_code")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LedgerEntry extends BaseEntity {

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Column(name = "gl_code", nullable = false, length = 20)
    private String glCode;

    @Column(name = "gl_description", length = 200)
    private String glDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false)
    private EntryType entryType;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "running_balance", precision = 19, scale = 4)
    private BigDecimal runningBalance;

    @Column(name = "entry_date", nullable = false)
    private Instant entryDate;

    @Column(name = "value_date")
    private Instant valueDate;

    @Column(name = "posting_date")
    private Instant postingDate;

    @Column(name = "period", length = 7)
    private String period;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "reference_number", length = 36)
    private String referenceNumber;

    @Column(name = "branch_code", length = 10)
    private String branchCode;

    @Column(name = "cost_center", length = 20)
    private String costCenter;

    @Column(name = "profit_center", length = 20)
    private String profitCenter;

    @Column(name = "is_reversed", nullable = false)
    @Builder.Default
    private boolean reversed = false;

    @Column(name = "reversal_entry_id")
    private UUID reversalEntryId;

    @Column(name = "posted_by", length = 100)
    private String postedBy;

    @Column(name = "batch_id", length = 36)
    private String batchId;

    public enum EntryType {
        DEBIT, CREDIT
    }
}
