package com.enterprise.banking.controller;

import com.enterprise.banking.model.InterestAccrual;
import com.enterprise.banking.model.LedgerEntry;
import com.enterprise.banking.service.InterestService;
import com.enterprise.banking.service.LedgerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ledger")
@RequiredArgsConstructor
@Tag(name = "Ledger", description = "Double-entry ledger management endpoints")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AUDITOR')")
class LedgerController {

    private final LedgerService ledgerService;

    @GetMapping("/transactions/{transactionId}/entries")
    @Operation(summary = "Get all ledger entries for a transaction")
    public ResponseEntity<List<LedgerEntry>> getTransactionEntries(@PathVariable UUID transactionId) {
        return ResponseEntity.ok(ledgerService.getTransactionEntries(transactionId));
    }

    @GetMapping("/gl/{glCode}/balance")
    @Operation(summary = "Get general ledger account balance")
    public ResponseEntity<BigDecimal> getGlBalance(
            @PathVariable String glCode,
            @RequestParam String period) {
        return ResponseEntity.ok(ledgerService.getGlBalance(glCode, period));
    }
}

@RestController
@RequestMapping("/api/v1/interest")
@RequiredArgsConstructor
@Tag(name = "Interest", description = "Interest accrual and posting endpoints")
@SecurityRequirement(name = "BearerAuth")
class InterestController {

    private final InterestService interestService;

    @GetMapping("/accounts/{accountId}/accruals")
    @Operation(summary = "Get interest accrual history for an account")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER') or #accountId == authentication.principal.id")
    public ResponseEntity<List<InterestAccrual>> getAccruals(
            @PathVariable UUID accountId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to) {
        return ResponseEntity.ok(interestService.getAccrualHistory(accountId, from, to));
    }

    @PostMapping("/calculate/compound")
    @Operation(summary = "Calculate compound interest")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'TELLER')")
    public ResponseEntity<BigDecimal> calculateCompound(
            @RequestParam BigDecimal principal,
            @RequestParam BigDecimal annualRate,
            @RequestParam int periods,
            @RequestParam(defaultValue = "MONTHLY") InterestAccrual.CompoundFrequency frequency) {
        return ResponseEntity.ok(interestService.calculateCompoundInterest(principal, annualRate, periods, frequency));
    }

    @PostMapping("/calculate/simple")
    @Operation(summary = "Calculate simple interest")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'TELLER')")
    public ResponseEntity<BigDecimal> calculateSimple(
            @RequestParam BigDecimal principal,
            @RequestParam BigDecimal annualRate,
            @RequestParam int days) {
        return ResponseEntity.ok(interestService.calculateSimpleInterest(principal, annualRate, days));
    }

    @PostMapping("/calculate/effective-rate")
    @Operation(summary = "Calculate effective annual rate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<BigDecimal> calculateEar(
            @RequestParam BigDecimal nominalRate,
            @RequestParam InterestAccrual.CompoundFrequency frequency) {
        return ResponseEntity.ok(interestService.calculateEffectiveAnnualRate(nominalRate, frequency));
    }

    @PostMapping("/trigger/daily-accrual")
    @Operation(summary = "Manually trigger daily interest accrual (admin only)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> triggerDailyAccrual() {
        interestService.dailyInterestAccrual();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/trigger/monthly-posting")
    @Operation(summary = "Manually trigger monthly interest posting (admin only)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> triggerMonthlyPosting() {
        interestService.monthlyInterestPosting();
        return ResponseEntity.noContent().build();
    }
}
