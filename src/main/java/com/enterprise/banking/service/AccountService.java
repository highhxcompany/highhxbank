package com.enterprise.banking.service;

import com.enterprise.banking.event.AccountEvent;
import com.enterprise.banking.exception.*;
import com.enterprise.banking.model.Account;
import com.enterprise.banking.model.User;
import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.UserRepository;
import com.enterprise.banking.util.AccountNumberGenerator;
import com.enterprise.banking.util.IbanGenerator;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.micrometer.core.annotation.Timed;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final AccountNumberGenerator accountNumberGenerator;
    private final IbanGenerator ibanGenerator;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditService auditService;
    private final MeterRegistry meterRegistry;
    private final LimitService limitService;

    @Transactional(isolation = Isolation.SERIALIZABLE)
    @Timed(value = "banking.account.create", description = "Account creation time")
    public Account createAccount(UUID userId, Account.AccountType accountType, String currency,
                                  BigDecimal initialDeposit, String productCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (!User.KycStatus.APPROVED.equals(user.getKycStatus())) {
            throw new ComplianceException("Account creation requires approved KYC status");
        }

        if (!User.UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new BusinessException("User account is not active");
        }

        long existingAccounts = accountRepository.countByUserId(userId);
        limitService.validateAccountCreationLimit(userId, accountType, existingAccounts);

        String accountNumber = accountNumberGenerator.generate();
        String iban = ibanGenerator.generate(accountNumber, currency);

        Account account = Account.builder()
                .accountNumber(accountNumber)
                .iban(iban)
                .user(user)
                .accountType(accountType)
                .status(Account.AccountStatus.ACTIVE)
                .currency(currency)
                .balance(initialDeposit != null ? initialDeposit : BigDecimal.ZERO)
                .availableBalance(initialDeposit != null ? initialDeposit : BigDecimal.ZERO)
                .productCode(productCode)
                .openedAt(Instant.now())
                .minimumBalance(getMinimumBalance(accountType))
                .dailyTransactionLimit(getDefaultDailyLimit(accountType))
                .monthlyTransactionLimit(getDefaultMonthlyLimit(accountType))
                .interestRate(getDefaultInterestRate(accountType))
                .build();

        Account saved = accountRepository.save(account);
        meterRegistry.counter("banking.accounts.created", "type", accountType.name()).increment();
        eventPublisher.publishEvent(new AccountEvent(AccountEvent.EventType.CREATED, saved));
        auditService.log("ACCOUNT_CREATED", "Account", saved.getId().toString(), null, account);
        log.info("Account created: {} for user: {}", saved.getAccountNumber(), userId);
        return saved;
    }

    @Cacheable(value = "accounts", key = "#accountNumber")
    @CircuitBreaker(name = "accountService")
    public Account findByAccountNumber(String accountNumber) {
        return accountRepository.findByAccountNumberAndDeletedFalse(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));
    }

    @Cacheable(value = "accounts", key = "#id")
    public Account findById(UUID id) {
        return accountRepository.findById(id)
                .filter(a -> !a.getDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
    }

    public List<Account> findByUserId(UUID userId) {
        return accountRepository.findByUserIdAndDeletedFalse(userId);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    @CacheEvict(value = "accounts", key = "#accountId")
    public void freeze(UUID accountId, String reason) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountId));

        if (Account.AccountStatus.FROZEN.equals(account.getStatus())) {
            return;
        }

        Account.AccountStatus prevStatus = account.getStatus();
        account.setStatus(Account.AccountStatus.FROZEN);
        accountRepository.save(account);

        eventPublisher.publishEvent(new AccountEvent(AccountEvent.EventType.FROZEN, account));
        auditService.log("ACCOUNT_FROZEN", "Account", accountId.toString(),
                prevStatus.name(), Account.AccountStatus.FROZEN.name());
        log.warn("Account {} frozen: {}", account.getAccountNumber(), reason);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    @CacheEvict(value = "accounts", key = "#accountId")
    public void unfreeze(UUID accountId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountId));

        account.setStatus(Account.AccountStatus.ACTIVE);
        accountRepository.save(account);

        eventPublisher.publishEvent(new AccountEvent(AccountEvent.EventType.UNFROZEN, account));
        auditService.log("ACCOUNT_UNFROZEN", "Account", accountId.toString(), "FROZEN", "ACTIVE");
        log.info("Account {} unfrozen", account.getAccountNumber());
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    @CacheEvict(value = "accounts", key = "#accountId")
    public void close(UUID accountId, String reason) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountId));

        if (account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new BusinessException("Account balance must be zero before closing");
        }

        if (account.getHoldAmount().compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException("Account has pending holds and cannot be closed");
        }

        account.setStatus(Account.AccountStatus.CLOSED);
        account.setClosedAt(Instant.now());
        accountRepository.save(account);

        eventPublisher.publishEvent(new AccountEvent(AccountEvent.EventType.CLOSED, account));
        auditService.log("ACCOUNT_CLOSED", "Account", accountId.toString(), "ACTIVE", "CLOSED");
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void placeHold(UUID accountId, BigDecimal amount, String reason) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        if (!account.isActive()) {
            throw new BusinessException("Account is not active");
        }

        if (account.getAvailableBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException("Insufficient balance for hold");
        }

        account.setHoldAmount(account.getHoldAmount().add(amount));
        account.setAvailableBalance(account.getAvailableBalance().subtract(amount));
        accountRepository.save(account);

        auditService.log("ACCOUNT_HOLD_PLACED", "Account", accountId.toString(),
                null, "Hold: " + amount + " for: " + reason);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void releaseHold(UUID accountId, BigDecimal amount) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        if (account.getHoldAmount().compareTo(amount) < 0) {
            throw new BusinessException("Hold amount is less than release amount");
        }

        account.setHoldAmount(account.getHoldAmount().subtract(amount));
        account.setAvailableBalance(account.getAvailableBalance().add(amount));
        accountRepository.save(account);
    }

    public Page<Account> findAll(Pageable pageable) {
        return accountRepository.findByStatusAndDeletedFalse(Account.AccountStatus.ACTIVE, pageable);
    }

    @Transactional
    @CacheEvict(value = "accounts", key = "#accountId")
    public void updateLimits(UUID accountId, BigDecimal dailyLimit, BigDecimal monthlyLimit) {
        Account account = findById(accountId);
        account.setDailyTransactionLimit(dailyLimit);
        account.setMonthlyTransactionLimit(monthlyLimit);
        accountRepository.save(account);
        auditService.log("ACCOUNT_LIMITS_UPDATED", "Account", accountId.toString(), null, null);
    }

    private BigDecimal getMinimumBalance(Account.AccountType type) {
        return switch (type) {
            case SAVINGS -> new BigDecimal("500.00");
            case CHECKING -> new BigDecimal("100.00");
            case MONEY_MARKET -> new BigDecimal("2500.00");
            default -> BigDecimal.ZERO;
        };
    }

    private BigDecimal getDefaultDailyLimit(Account.AccountType type) {
        return switch (type) {
            case CHECKING -> new BigDecimal("10000.00");
            case SAVINGS -> new BigDecimal("5000.00");
            case MONEY_MARKET -> new BigDecimal("50000.00");
            default -> new BigDecimal("10000.00");
        };
    }

    private BigDecimal getDefaultMonthlyLimit(Account.AccountType type) {
        return switch (type) {
            case CHECKING -> new BigDecimal("100000.00");
            case SAVINGS -> new BigDecimal("50000.00");
            case MONEY_MARKET -> new BigDecimal("500000.00");
            default -> new BigDecimal("100000.00");
        };
    }

    private BigDecimal getDefaultInterestRate(Account.AccountType type) {
        return switch (type) {
            case SAVINGS -> new BigDecimal("0.045");
            case MONEY_MARKET -> new BigDecimal("0.052");
            case CERTIFICATE_OF_DEPOSIT -> new BigDecimal("0.058");
            default -> BigDecimal.ZERO;
        };
    }
}
