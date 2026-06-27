package com.enterprise.banking.service;

import com.enterprise.banking.exception.LimitExceededException;
import com.enterprise.banking.model.Account;
import com.enterprise.banking.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class LimitService {

    private final TransactionRepository transactionRepository;

    private static final int MAX_ACCOUNTS_PER_USER = 10;
    private static final int MAX_SAVINGS_PER_USER = 3;
    private static final int MAX_CHECKING_PER_USER = 2;

    @Transactional(readOnly = true)
    public void validateTransactionLimits(Account account, BigDecimal amount) {
        if (account.getDailyTransactionLimit() != null) {
            BigDecimal dailyUsed = transactionRepository.sumAmountSince(
                    account.getId(), Instant.now().minus(24, ChronoUnit.HOURS));
            if (dailyUsed.add(amount).compareTo(account.getDailyTransactionLimit()) > 0) {
                throw new LimitExceededException(
                        "Daily transaction limit of " + account.getDailyTransactionLimit() + " exceeded");
            }
        }

        if (account.getMonthlyTransactionLimit() != null) {
            BigDecimal monthlyUsed = transactionRepository.sumAmountSince(
                    account.getId(), Instant.now().minus(30, ChronoUnit.DAYS));
            if (monthlyUsed.add(amount).compareTo(account.getMonthlyTransactionLimit()) > 0) {
                throw new LimitExceededException(
                        "Monthly transaction limit of " + account.getMonthlyTransactionLimit() + " exceeded");
            }
        }
    }

    public void validateAccountCreationLimit(UUID userId, Account.AccountType type, long existingCount) {
        if (existingCount >= MAX_ACCOUNTS_PER_USER) {
            throw new LimitExceededException("Maximum number of accounts (" + MAX_ACCOUNTS_PER_USER + ") reached");
        }
    }

    @Transactional(readOnly = true)
    public BigDecimal getDailyUsage(UUID accountId) {
        return transactionRepository.sumAmountSince(accountId, Instant.now().minus(24, ChronoUnit.HOURS));
    }

    @Transactional(readOnly = true)
    public BigDecimal getMonthlyUsage(UUID accountId) {
        return transactionRepository.sumAmountSince(accountId, Instant.now().minus(30, ChronoUnit.DAYS));
    }
}
