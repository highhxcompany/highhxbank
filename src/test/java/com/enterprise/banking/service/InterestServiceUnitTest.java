package com.enterprise.banking.service;

import com.enterprise.banking.model.InterestAccrual;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.assertj.core.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class InterestServiceUnitTest {

    @Mock com.enterprise.banking.repository.AccountRepository accountRepository;
    @Mock com.enterprise.banking.repository.InterestAccrualRepository interestAccrualRepository;
    @Mock TransactionService transactionService;
    @Mock AuditService auditService;

    @InjectMocks InterestService interestService;

    @Test
    @DisplayName("Simple interest = P * R * T / 365")
    void testSimpleInterest() {
        BigDecimal principal = new BigDecimal("10000.00");
        BigDecimal rate = new BigDecimal("0.05");
        int days = 365;

        BigDecimal result = interestService.calculateSimpleInterest(principal, rate, days);

        assertThat(result).isEqualByComparingTo("500.0000");
    }

    @Test
    @DisplayName("Simple interest for partial year")
    void testSimpleInterestPartialYear() {
        BigDecimal principal = new BigDecimal("12000.00");
        BigDecimal rate = new BigDecimal("0.06");
        int days = 30;

        BigDecimal result = interestService.calculateSimpleInterest(principal, rate, days);
        BigDecimal expected = principal.multiply(rate)
                .multiply(new BigDecimal(days))
                .divide(new BigDecimal("365"), 4, RoundingMode.HALF_UP);

        assertThat(result).isEqualByComparingTo(expected);
    }

    @Test
    @DisplayName("Compound interest is always greater than simple interest (same rate, period > 1 year)")
    void testCompoundGreaterThanSimple() {
        BigDecimal principal = new BigDecimal("10000.00");
        BigDecimal rate = new BigDecimal("0.05");

        BigDecimal simple = interestService.calculateSimpleInterest(principal, rate, 365);
        BigDecimal compound = interestService.calculateCompoundInterest(
                principal, rate, 365, InterestAccrual.CompoundFrequency.MONTHLY);

        assertThat(compound).isGreaterThan(simple);
    }

    @ParameterizedTest
    @CsvSource({
            "DAILY,   365, 0.051267",
            "MONTHLY,  12, 0.051162",
            "QUARTERLY, 4, 0.050945",
            "ANNUALLY,  1, 0.050000"
    })
    @DisplayName("Effective annual rate increases with compounding frequency")
    void testEffectiveAnnualRate(InterestAccrual.CompoundFrequency frequency, int n, String expectedEar) {
        BigDecimal nominalRate = new BigDecimal("0.05");
        BigDecimal ear = interestService.calculateEffectiveAnnualRate(nominalRate, frequency);

        assertThat(ear.setScale(6, RoundingMode.HALF_UP))
                .isEqualByComparingTo(new BigDecimal(expectedEar));
    }

    @Test
    @DisplayName("Compound interest with 0 rate returns 0")
    void testZeroRateCompoundInterest() {
        BigDecimal result = interestService.calculateCompoundInterest(
                new BigDecimal("10000.00"), BigDecimal.ZERO, 365,
                InterestAccrual.CompoundFrequency.MONTHLY);

        assertThat(result).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Daily compounding for 1 year matches formula exactly")
    void testDailyCompoundingFormula() {
        BigDecimal principal = new BigDecimal("1000.00");
        BigDecimal rate = new BigDecimal("0.1");

        BigDecimal result = interestService.calculateCompoundInterest(
                principal, rate, 365, InterestAccrual.CompoundFrequency.DAILY);

        double expected = 1000 * (Math.pow(1 + 0.1 / 365.0, 365) - 1);
        assertThat(result.doubleValue()).isCloseTo(expected, within(0.01));
    }
}
