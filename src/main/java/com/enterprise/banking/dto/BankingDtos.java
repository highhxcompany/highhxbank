package com.enterprise.banking.dto;

import com.enterprise.banking.model.Account;
import com.enterprise.banking.model.Transaction;
import com.enterprise.banking.model.User;
import jakarta.validation.constraints.*;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class BankingDtos {

    private BankingDtos() {}

    @Data
    public static class LoginRequest {
        @NotBlank String username;
        @NotBlank String password;
        String mfaCode;
        String deviceFingerprint;
    }

    @Data
    @Builder
    public static class AuthResponse {
        String accessToken;
        String refreshToken;
        long expiresIn;
        String tokenType;
        UserSummary user;
    }

    @Data
    public static class RefreshTokenRequest {
        @NotBlank String refreshToken;
    }

    @Data
    public static class RegisterRequest {
        @NotBlank @Size(min = 3, max = 50) String username;
        @NotBlank @Email String email;
        @NotBlank @Size(min = 12, max = 128) String password;
        @NotBlank @Size(max = 100) String firstName;
        @NotBlank @Size(max = 100) String lastName;
        @Pattern(regexp = "^\\+?[1-9]\\d{1,14}$") String phoneNumber;
        String nationalId;
        @NotBlank @Size(min = 2, max = 2) String country;
    }

    @Data
    @Builder
    public static class UserResponse {
        UUID id;
        String username;
        String email;
        String firstName;
        String lastName;
        String phoneNumber;
        User.UserStatus status;
        User.KycStatus kycStatus;
        boolean mfaEnabled;
        Set<User.UserRole> roles;
        Instant createdAt;
        Instant lastLoginAt;
        Double riskScore;
        String customerSegment;
        List<AccountSummary> accounts;
    }

    @Data
    @Builder
    public static class UserSummary {
        UUID id;
        String username;
        String email;
        User.UserStatus status;
        Set<User.UserRole> roles;
    }

    @Data
    public static class CreateAccountRequest {
        @NotNull Account.AccountType accountType;
        @NotBlank @Size(min = 3, max = 3) String currency;
        @DecimalMin("0.00") BigDecimal initialDeposit;
        String productCode;
    }

    @Data
    @Builder
    public static class AccountResponse {
        UUID id;
        String accountNumber;
        String iban;
        Account.AccountType accountType;
        Account.AccountStatus status;
        String currency;
        BigDecimal balance;
        BigDecimal availableBalance;
        BigDecimal holdAmount;
        BigDecimal interestRate;
        BigDecimal dailyTransactionLimit;
        BigDecimal monthlyTransactionLimit;
        Instant openedAt;
        Instant lastTransactionAt;
        String branchCode;
        String productCode;
    }

    @Data
    @Builder
    public static class AccountSummary {
        UUID id;
        String accountNumber;
        Account.AccountType accountType;
        Account.AccountStatus status;
        String currency;
        BigDecimal balance;
        BigDecimal availableBalance;
    }

    @Data
    public static class TransferRequest {
        @NotBlank String sourceAccountNumber;
        @NotBlank String destinationAccountNumber;
        @NotNull @DecimalMin("0.01") BigDecimal amount;
        @NotBlank @Size(min = 3, max = 3) String currency;
        @Size(max = 500) String description;
        @NotNull Transaction.Channel channel;
        String idempotencyKey;
    }

    @Data
    public static class DepositRequest {
        @NotNull @DecimalMin("0.01") BigDecimal amount;
        @NotBlank @Size(min = 3, max = 3) String currency;
        @Size(max = 500) String description;
        @NotNull Transaction.Channel channel;
    }

    @Data
    public static class WithdrawalRequest {
        @NotNull @DecimalMin("0.01") BigDecimal amount;
        @NotBlank @Size(min = 3, max = 3) String currency;
        @Size(max = 500) String description;
        @NotNull Transaction.Channel channel;
    }

    @Data
    @Builder
    public static class TransactionResponse {
        UUID id;
        String referenceNumber;
        String correlationId;
        String sourceAccountNumber;
        String destinationAccountNumber;
        Transaction.TransactionType transactionType;
        Transaction.TransactionStatus status;
        BigDecimal amount;
        String currency;
        BigDecimal feeAmount;
        String description;
        Transaction.Channel channel;
        Instant createdAt;
        Instant processedAt;
        Instant valueDate;
        Double fraudScore;
        Transaction.FraudFlag fraudFlag;
        boolean amlFlagged;
        boolean requiresApproval;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank String currentPassword;
        @NotBlank @Size(min = 12, max = 128) String newPassword;
    }

    @Data
    public static class MfaVerifyRequest {
        @NotBlank @Size(min = 6, max = 6) String code;
    }

    @Data
    public static class UpdateLimitsRequest {
        @NotNull @DecimalMin("0.01") BigDecimal dailyLimit;
        @NotNull @DecimalMin("0.01") BigDecimal monthlyLimit;
    }

    @Data
    public static class ReverseTransactionRequest {
        @NotBlank @Size(max = 500) String reason;
    }

    @Data
    public static class UpdateKycRequest {
        @NotNull User.KycStatus kycStatus;
        @Size(max = 1000) String notes;
    }

    @Data
    public static class ResolveFraudAlertRequest {
        @NotBlank @Size(max = 1000) String notes;
        boolean falsePositive;
    }

    @Data
    @Builder
    public static class PagedResponse<T> {
        List<T> content;
        int page;
        int size;
        long totalElements;
        int totalPages;
        boolean last;
    }
}
