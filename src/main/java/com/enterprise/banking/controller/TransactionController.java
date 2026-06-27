package com.enterprise.banking.controller;

import com.enterprise.banking.dto.BankingDtos.*;
import com.enterprise.banking.model.Account;
import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.security.BankingUserPrincipal;
import com.enterprise.banking.service.AccountService;
import com.enterprise.banking.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Tag(name = "Transactions", description = "Transaction processing endpoints")
@SecurityRequirement(name = "BearerAuth")
public class TransactionController {

    private final TransactionService transactionService;
    private final AccountService accountService;

    @PostMapping("/transfer")
    @Operation(summary = "Initiate a fund transfer between accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<TransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        String correlationId = request.getIdempotencyKey() != null
                ? request.getIdempotencyKey() : UUID.randomUUID().toString();
        Account sourceAccount = accountService.findByAccountNumber(request.getSourceAccountNumber());
        Account destAccount = accountService.findByAccountNumber(request.getDestinationAccountNumber());
        if (!sourceAccount.getUser().getId().equals(principal.getId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Transaction txn = transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                request.getAmount(), request.getCurrency(),
                request.getDescription(), request.getChannel(), correlationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(mapToResponse(txn));
    }

    @PostMapping("/accounts/{accountId}/deposit")
    @PreAuthorize("hasAnyRole('ADMIN', 'TELLER', 'MANAGER')")
    @Operation(summary = "Deposit funds into an account")
    public ResponseEntity<TransactionResponse> deposit(@PathVariable UUID accountId,
            @Valid @RequestBody DepositRequest request) {
        Transaction txn = transactionService.processDeposit(
                accountId, request.getAmount(), request.getCurrency(),
                request.getDescription(), request.getChannel());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapToResponse(txn));
    }

    @PostMapping("/accounts/{accountId}/withdraw")
    @Operation(summary = "Withdraw funds from an account")
    public ResponseEntity<TransactionResponse> withdraw(@PathVariable UUID accountId,
            @Valid @RequestBody WithdrawalRequest request,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        Account account = accountService.findById(accountId);
        if (!account.getUser().getId().equals(principal.getId()) && !hasElevatedRole(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Transaction txn = transactionService.processWithdrawal(
                accountId, request.getAmount(), request.getCurrency(),
                request.getDescription(), request.getChannel());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapToResponse(txn));
    }

    @PostMapping("/{transactionId}/reverse")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Reverse a completed transaction")
    public ResponseEntity<TransactionResponse> reverse(@PathVariable UUID transactionId,
            @Valid @RequestBody ReverseTransactionRequest request) {
        return ResponseEntity.ok(mapToResponse(transactionService.reverseTransaction(transactionId, request.getReason())));
    }

    @PostMapping("/{transactionId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'COMPLIANCE')")
    @Operation(summary = "Approve a pending transaction")
    public ResponseEntity<TransactionResponse> approve(@PathVariable UUID transactionId,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        return ResponseEntity.ok(mapToResponse(transactionService.approveTransaction(transactionId, principal.getId())));
    }

    @GetMapping("/accounts/{accountId}")
    @Operation(summary = "Get transaction history for an account")
    public ResponseEntity<Page<TransactionResponse>> getByAccount(@PathVariable UUID accountId,
            @AuthenticationPrincipal BankingUserPrincipal principal,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        Account account = accountService.findById(accountId);
        if (!account.getUser().getId().equals(principal.getId()) && !hasElevatedRole(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(transactionService.findByAccount(accountId, pageable).map(this::mapToResponse));
    }

    @GetMapping("/reference/{referenceNumber}")
    @Operation(summary = "Get transaction by reference number")
    public ResponseEntity<TransactionResponse> getByReference(@PathVariable String referenceNumber) {
        return ResponseEntity.ok(mapToResponse(transactionService.findByReferenceNumber(referenceNumber)));
    }

    private TransactionResponse mapToResponse(Transaction t) {
        return TransactionResponse.builder()
                .id(t.getId()).referenceNumber(t.getReferenceNumber()).correlationId(t.getCorrelationId())
                .sourceAccountNumber(t.getSourceAccountNumber()).destinationAccountNumber(t.getDestinationAccountNumber())
                .transactionType(t.getTransactionType()).status(t.getStatus()).amount(t.getAmount())
                .currency(t.getCurrency()).feeAmount(t.getFeeAmount()).description(t.getDescription())
                .channel(t.getChannel()).createdAt(t.getCreatedAt()).processedAt(t.getProcessedAt())
                .valueDate(t.getValueDate()).fraudScore(t.getFraudScore()).fraudFlag(t.getFraudFlag())
                .amlFlagged(t.isAmlFlagged()).requiresApproval(t.isRequiresApproval()).build();
    }

    private boolean hasElevatedRole(BankingUserPrincipal principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> List.of("ROLE_ADMIN","ROLE_MANAGER","ROLE_TELLER","ROLE_COMPLIANCE")
                        .contains(a.getAuthority()));
    }
}
