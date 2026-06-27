package com.enterprise.banking.controller;

import com.enterprise.banking.dto.BankingDtos.*;
import com.enterprise.banking.model.Account;
import com.enterprise.banking.security.BankingUserPrincipal;
import com.enterprise.banking.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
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
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Tag(name = "Accounts", description = "Account management endpoints")
@SecurityRequirement(name = "BearerAuth")
public class AccountController {

    private final AccountService accountService;

    @PostMapping
    @Operation(summary = "Create a new bank account")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        Account account = accountService.createAccount(
                principal.getId(), request.getAccountType(),
                request.getCurrency(), request.getInitialDeposit(), request.getProductCode());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapToResponse(account));
    }

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Get account details by account number")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String accountNumber,
                                                       @AuthenticationPrincipal BankingUserPrincipal principal) {
        Account account = accountService.findByAccountNumber(accountNumber);
        if (!account.getUser().getId().equals(principal.getId()) &&
                !hasAdminRole(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(mapToResponse(account));
    }

    @GetMapping("/my")
    @Operation(summary = "Get all accounts for the authenticated user")
    public ResponseEntity<List<AccountSummary>> getMyAccounts(
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        List<AccountSummary> accounts = accountService.findByUserId(principal.getId())
                .stream().map(this::mapToSummary).toList();
        return ResponseEntity.ok(accounts);
    }

    @GetMapping
    @Operation(summary = "Get all accounts (admin only)")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Page<AccountResponse>> getAllAccounts(
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        Page<Account> accounts = accountService.findAll(pageable);
        Page<AccountResponse> response = accounts.map(this::mapToResponse);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{accountId}/freeze")
    @Operation(summary = "Freeze an account")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE', 'MANAGER')")
    public ResponseEntity<Void> freezeAccount(@PathVariable UUID accountId,
                                               @RequestParam String reason) {
        accountService.freeze(accountId, reason);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{accountId}/unfreeze")
    @Operation(summary = "Unfreeze an account")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE', 'MANAGER')")
    public ResponseEntity<Void> unfreezeAccount(@PathVariable UUID accountId) {
        accountService.unfreeze(accountId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{accountId}/close")
    @Operation(summary = "Close an account")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Void> closeAccount(@PathVariable UUID accountId,
                                              @RequestParam String reason) {
        accountService.close(accountId, reason);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{accountId}/limits")
    @Operation(summary = "Update transaction limits")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Void> updateLimits(@PathVariable UUID accountId,
                                              @Valid @RequestBody UpdateLimitsRequest request) {
        accountService.updateLimits(accountId, request.getDailyLimit(), request.getMonthlyLimit());
        return ResponseEntity.noContent().build();
    }

    private AccountResponse mapToResponse(Account a) {
        return AccountResponse.builder()
                .id(a.getId())
                .accountNumber(a.getAccountNumber())
                .iban(a.getIban())
                .accountType(a.getAccountType())
                .status(a.getStatus())
                .currency(a.getCurrency())
                .balance(a.getBalance())
                .availableBalance(a.getAvailableBalance())
                .holdAmount(a.getHoldAmount())
                .interestRate(a.getInterestRate())
                .dailyTransactionLimit(a.getDailyTransactionLimit())
                .monthlyTransactionLimit(a.getMonthlyTransactionLimit())
                .openedAt(a.getOpenedAt())
                .lastTransactionAt(a.getLastTransactionAt())
                .branchCode(a.getBranchCode())
                .productCode(a.getProductCode())
                .build();
    }

    private AccountSummary mapToSummary(Account a) {
        return AccountSummary.builder()
                .id(a.getId())
                .accountNumber(a.getAccountNumber())
                .accountType(a.getAccountType())
                .status(a.getStatus())
                .currency(a.getCurrency())
                .balance(a.getBalance())
                .availableBalance(a.getAvailableBalance())
                .build();
    }

    private boolean hasAdminRole(BankingUserPrincipal principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") ||
                        a.getAuthority().equals("ROLE_MANAGER"));
    }
}
