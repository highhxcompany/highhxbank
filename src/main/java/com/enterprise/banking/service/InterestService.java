package com.enterprise.banking.service;

import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.InterestAccrualRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class InterestService {

    private final AccountRepository accountRepository;
    private final InterestAccrualRepository interestAccrualRepository;
    private final TransactionService transactionService;
    private final AuditService auditService;

    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("365");
    private static final DateTimeFormatter PERIOD_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

    @Scheduled(cron = "${banking.interest.calculation.schedule:0 0 1 * * ?}")
    @Transactional
    public void dailyInterestAccrual() {
        log.info("Starting daily interest accrual...");
        LocalDate today = LocalDate.now();
        String period = YearMonth.now().format(PERIOD_FORMATTER);

        List<Account> interestBearingAccounts = accountRepository.findInterestBearingAccounts();

        int processed = 0;
        int failed = 0;

        for (Account account : interestBearingAccounts) {
            try {
                accrueInterestForAccount(account, today, period);
                processed++;
            } catch (Exception e) {
                log.error("Interest accrual failed for account: {}", account.getAccountNumber(), e);
                failed++;
            }
        }

        log.info("Daily interest accrual completed. Processed: {}, Failed: {}", processed, failed);
        auditService.log("DAILY_INTEREST_ACCRUAL", "InterestAccrual", null,
                null, "Processed: " + processed + ", Failed: " + failed);
    }

    @Transactional
    public void accrueInterestForAccount(Account account, LocalDate date, String period) {
        if (interestAccrualRepository.findByAccountIdAndAccrualDate(account.getId(), date).isPresent()) {
            return;
        }

        BigDecimal principalBalance = account.getBalance();
        if (principalBalance.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        BigDecimal annualRate = account.getInterestRate();
        if (annualRate.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        InterestAccrual.CompoundFrequency frequency = InterestAccrual.CompoundFrequency.DAILY;
        BigDecimal dailyAccrual = calculateDailyAccrual(principalBalance, annualRate, frequency);

        BigDecimal cumulativeAccrual = interestAccrualRepository
                .sumPendingAccrualForPeriod(account.getId(), period)
                .orElse(BigDecimal.ZERO)
                .add(dailyAccrual);

        InterestAccrual accrual = InterestAccrual.builder()
                .account(account)
                .accrualDate(date)
                .principalBalance(principalBalance)
                .interestRate(annualRate)
                .dailyAccrual(dailyAccrual)
                .cumulativeAccrual(cumulativeAccrual)
                .compoundedAmount(cumulativeAccrual)
                .compoundFrequency(frequency)
                .status(InterestAccrual.AccrualStatus.ACCRUED)
                .period(period)
                .currency(account.getCurrency())
                .build();

        interestAccrualRepository.save(accrual);
    }

    @Scheduled(cron = "0 0 2 1 * ?")
    @Transactional
    public void monthlyInterestPosting() {
        log.info("Starting monthly interest posting...");
        List<InterestAccrual> pendingAccruals = interestAccrualRepository.findAllPendingPostings();

        for (InterestAccrual accrual : pendingAccruals) {
            try {
                postInterestToAccount(accrual);
            } catch (Exception e) {
                log.error("Interest posting failed for accrual: {}", accrual.getId(), e);
            }
        }

        log.info("Monthly interest posting completed for {} accruals", pendingAccruals.size());
    }

    @Transactional
    public void postInterestToAccount(InterestAccrual accrual) {
        Account account = accrual.getAccount();
        BigDecimal interestAmount = accrual.getCumulativeAccrual().setScale(2, RoundingMode.HALF_UP);

        if (interestAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        Transaction txn = transactionService.processDeposit(
                account.getId(),
                interestAmount,
                accrual.getCurrency(),
                "Monthly Interest Credit - " + accrual.getPeriod(),
                Transaction.Channel.SCHEDULER
        );

        interestAccrualRepository.markAsPosted(accrual.getId(), txn.getId());

        log.info("Interest posted: {} {} to account: {}",
                interestAmount, accrual.getCurrency(), account.getAccountNumber());
    }

    public BigDecimal calculateCompoundInterest(BigDecimal principal, BigDecimal annualRate,
                                                  int periods, InterestAccrual.CompoundFrequency frequency) {
        int n = getCompoundingFrequencyN(frequency);
        double r = annualRate.doubleValue();
        double t = (double) periods / 365.0;

        BigDecimal compoundFactor = new BigDecimal(Math.pow(1 + r / n, n * t));
        return principal.multiply(compoundFactor).subtract(principal)
                .setScale(4, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateSimpleInterest(BigDecimal principal, BigDecimal annualRate, int days) {
        return principal.multiply(annualRate)
                .multiply(new BigDecimal(days))
                .divide(DAYS_IN_YEAR, 8, RoundingMode.HALF_UP)
                .setScale(4, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateEffectiveAnnualRate(BigDecimal nominalRate, InterestAccrual.CompoundFrequency frequency) {
        int n = getCompoundingFrequencyN(frequency);
        double r = nominalRate.doubleValue();
        double ear = Math.pow(1 + r / n, n) - 1;
        return new BigDecimal(ear).setScale(6, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateDailyAccrual(BigDecimal principal, BigDecimal annualRate,
                                               InterestAccrual.CompoundFrequency frequency) {
        return switch (frequency) {
            case DAILY -> principal.multiply(annualRate).divide(DAYS_IN_YEAR, 8, RoundingMode.HALF_UP);
            case SIMPLE -> calculateSimpleInterest(principal, annualRate, 1);
            default -> principal.multiply(annualRate).divide(DAYS_IN_YEAR, 8, RoundingMode.HALF_UP);
        };
    }

    private int getCompoundingFrequencyN(InterestAccrual.CompoundFrequency frequency) {
        return switch (frequency) {
            case DAILY -> 365;
            case WEEKLY -> 52;
            case MONTHLY -> 12;
            case QUARTERLY -> 4;
            case SEMI_ANNUALLY -> 2;
            case ANNUALLY -> 1;
            default -> 1;
        };
    }

    public List<InterestAccrual> getAccrualHistory(UUID accountId, LocalDate from, LocalDate to) {
        return interestAccrualRepository.findByAccountIdAndAccrualDateBetween(accountId, from, to);
    }
}
