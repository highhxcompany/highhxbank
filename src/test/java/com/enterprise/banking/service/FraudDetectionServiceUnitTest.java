package com.enterprise.banking.service;

import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.FraudAlertRepository;
import com.enterprise.banking.repository.TransactionRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FraudDetectionServiceUnitTest {

    @Mock TransactionRepository transactionRepository;
    @Mock FraudAlertRepository fraudAlertRepository;
    @Mock AuditService auditService;
    @Mock io.micrometer.core.instrument.MeterRegistry meterRegistry;

    @InjectMocks FraudDetectionService fraudDetectionService;

    private Account account;
    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(UUID.randomUUID());
        user.setCountry("US");

        account = new Account();
        account.setId(UUID.randomUUID());
        account.setAccountNumber("1234567890");
        account.setBalance(new BigDecimal("5000.00"));
        account.setUser(user);
        account.setOpenedAt(Instant.now().minusSeconds(365 * 24 * 3600));

        io.micrometer.core.instrument.DistributionSummary mockSummary =
                mock(io.micrometer.core.instrument.DistributionSummary.class);
        io.micrometer.core.instrument.Counter mockCounter =
                mock(io.micrometer.core.instrument.Counter.class);
        when(meterRegistry.summary(anyString())).thenReturn(mockSummary);
        when(meterRegistry.counter(anyString())).thenReturn(mockCounter);
    }

    @Test
    @DisplayName("Normal transaction gets low fraud score")
    void testLowFraudScore() {
        Transaction txn = buildTransaction(new BigDecimal("100.00"), "US");

        when(transactionRepository.countTransactionsSince(any(), any())).thenReturn(2L);
        when(transactionRepository.sumAmountSince(any(), any())).thenReturn(new BigDecimal("500.00"));
        when(transactionRepository.findRecentOutgoing(any(), any())).thenReturn(Collections.emptyList());
        when(fraudAlertRepository.countByAccountIdAndStatusAndCreatedAtAfter(any(), any(), any())).thenReturn(0L);

        double score = fraudDetectionService.assess(txn, account);

        assertThat(score).isBetween(0.0, 0.5);
    }

    @Test
    @DisplayName("High-risk country transaction gets elevated score")
    void testHighRiskCountryElevatesScore() {
        Transaction txn = buildTransaction(new BigDecimal("500.00"), "KP");

        when(transactionRepository.countTransactionsSince(any(), any())).thenReturn(1L);
        when(transactionRepository.sumAmountSince(any(), any())).thenReturn(BigDecimal.ZERO);
        when(transactionRepository.findRecentOutgoing(any(), any())).thenReturn(Collections.emptyList());
        when(fraudAlertRepository.countByAccountIdAndStatusAndCreatedAtAfter(any(), any(), any())).thenReturn(0L);

        double score = fraudDetectionService.assess(txn, account);

        assertThat(score).isGreaterThan(0.4);
    }

    @Test
    @DisplayName("Velocity breach increases fraud score")
    void testVelocityBreachIncreasesScore() {
        Transaction txn = buildTransaction(new BigDecimal("200.00"), "US");

        when(transactionRepository.countTransactionsSince(any(), any())).thenReturn(80L);
        when(transactionRepository.sumAmountSince(any(), any())).thenReturn(new BigDecimal("5000.00"));
        when(transactionRepository.findRecentOutgoing(any(), any())).thenReturn(Collections.emptyList());
        when(fraudAlertRepository.countByAccountIdAndStatusAndCreatedAtAfter(any(), any(), any())).thenReturn(0L);

        double score = fraudDetectionService.assess(txn, account);

        assertThat(score).isGreaterThan(0.3);
    }

    @Test
    @DisplayName("Fraud alert creation persists with correct severity")
    void testFraudAlertCreation() {
        Transaction txn = buildTransaction(new BigDecimal("10000.00"), "US");
        txn.setId(UUID.randomUUID());

        FraudAlert mockAlert = new FraudAlert();
        mockAlert.setId(UUID.randomUUID());
        mockAlert.setSeverity(FraudAlert.Severity.CRITICAL);
        when(fraudAlertRepository.save(any())).thenReturn(mockAlert);

        FraudAlert alert = fraudDetectionService.createAlert(txn, account, 0.96);

        assertThat(alert.getSeverity()).isEqualTo(FraudAlert.Severity.CRITICAL);
        verify(fraudAlertRepository).save(argThat(a -> a.getFraudScore() == 0.96));
    }

    private Transaction buildTransaction(BigDecimal amount, String country) {
        Transaction txn = new Transaction();
        txn.setReferenceNumber(UUID.randomUUID().toString());
        txn.setAmount(amount);
        txn.setCurrency("USD");
        txn.setTransactionType(Transaction.TransactionType.TRANSFER);
        txn.setGeolocation("country=" + country);
        txn.setFeeAmount(BigDecimal.ZERO);
        return txn;
    }
}
