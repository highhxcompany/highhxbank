package com.enterprise.banking.service;

import com.enterprise.banking.exception.InsufficientFundsException;
import com.enterprise.banking.exception.BusinessException;
import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceUnitTest {

    @Mock TransactionRepository transactionRepository;
    @Mock AccountRepository accountRepository;
    @Mock FraudDetectionService fraudDetectionService;
    @Mock LedgerService ledgerService;
    @Mock AuditService auditService;
    @Mock ComplianceService complianceService;
    @Mock LimitService limitService;
    @Mock NotificationService notificationService;
    @Mock io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;

    @InjectMocks TransactionService transactionService;

    private Account sourceAccount;
    private Account destAccount;
    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setId(UUID.randomUUID());
        testUser.setUsername("testuser");
        testUser.setStatus(User.UserStatus.ACTIVE);

        sourceAccount = new Account();
        sourceAccount.setId(UUID.randomUUID());
        sourceAccount.setAccountNumber("1234567890");
        sourceAccount.setBalance(new BigDecimal("5000.00"));
        sourceAccount.setAvailableBalance(new BigDecimal("5000.00"));
        sourceAccount.setHoldAmount(BigDecimal.ZERO);
        sourceAccount.setOverdraftLimit(BigDecimal.ZERO);
        sourceAccount.setCurrency("USD");
        sourceAccount.setStatus(Account.AccountStatus.ACTIVE);
        sourceAccount.setAccountType(Account.AccountType.CHECKING);
        sourceAccount.setUser(testUser);

        destAccount = new Account();
        destAccount.setId(UUID.randomUUID());
        destAccount.setAccountNumber("0987654321");
        destAccount.setBalance(new BigDecimal("2000.00"));
        destAccount.setAvailableBalance(new BigDecimal("2000.00"));
        destAccount.setHoldAmount(BigDecimal.ZERO);
        destAccount.setCurrency("USD");
        destAccount.setStatus(Account.AccountStatus.ACTIVE);
        destAccount.setAccountType(Account.AccountType.SAVINGS);
        destAccount.setUser(testUser);

        io.micrometer.core.instrument.Counter mockCounter = mock(io.micrometer.core.instrument.Counter.class);
        io.micrometer.core.instrument.DistributionSummary mockSummary = mock(io.micrometer.core.instrument.DistributionSummary.class);
        when(meterRegistry.counter(anyString(), any(String[].class))).thenReturn(mockCounter);
        when(meterRegistry.summary(anyString())).thenReturn(mockSummary);
    }

    @Test
    @DisplayName("Successful transfer debits source and credits destination")
    void testSuccessfulTransfer() {
        String correlationId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("1000.00");

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(false);
        when(accountRepository.findByIdForUpdate(sourceAccount.getId())).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(destAccount.getId())).thenReturn(Optional.of(destAccount));
        when(fraudDetectionService.assess(any(), any())).thenReturn(0.1);
        when(transactionRepository.save(any())).thenAnswer(inv -> {
            Transaction t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });
        when(transactionRepository.sumAmountSince(any(), any())).thenReturn(BigDecimal.ZERO);

        Transaction result = transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                amount, "USD", "Test", Transaction.Channel.WEB, correlationId);

        assertThat(result.getStatus()).isEqualTo(Transaction.TransactionStatus.COMPLETED);
        assertThat(sourceAccount.getBalance()).isLessThan(new BigDecimal("5000.00"));
        assertThat(destAccount.getBalance()).isGreaterThan(new BigDecimal("2000.00"));
        verify(ledgerService).postTransaction(any());
        verify(notificationService).notifyTransactionComplete(any());
    }

    @Test
    @DisplayName("Transfer fails with insufficient funds")
    void testInsufficientFunds() {
        String correlationId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("9999.00");

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(false);
        when(accountRepository.findByIdForUpdate(sourceAccount.getId())).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(destAccount.getId())).thenReturn(Optional.of(destAccount));

        assertThatThrownBy(() -> transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                amount, "USD", "Test", Transaction.Channel.WEB, correlationId))
                .isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    @DisplayName("Fraud score above 0.95 blocks transaction")
    void testHighFraudScoreBlocksTransaction() {
        String correlationId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("500.00");

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(false);
        when(accountRepository.findByIdForUpdate(sourceAccount.getId())).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(destAccount.getId())).thenReturn(Optional.of(destAccount));
        when(fraudDetectionService.assess(any(), any())).thenReturn(0.97);
        when(transactionRepository.save(any())).thenAnswer(inv -> {
            Transaction t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });
        when(transactionRepository.sumAmountSince(any(), any())).thenReturn(BigDecimal.ZERO);

        assertThatThrownBy(() -> transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                amount, "USD", "Suspicious", Transaction.Channel.WEB, correlationId))
                .isInstanceOf(com.enterprise.banking.exception.FraudException.class);

        verify(fraudDetectionService).createAlert(any(), any(), eq(0.97));
    }

    @Test
    @DisplayName("Idempotency: duplicate correlationId returns existing transaction")
    void testIdempotency() {
        String correlationId = UUID.randomUUID().toString();
        Transaction existing = new Transaction();
        existing.setId(UUID.randomUUID());
        existing.setReferenceNumber("EXISTING-REF");
        existing.setStatus(Transaction.TransactionStatus.COMPLETED);

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(true);
        when(transactionRepository.findByCorrelationId(correlationId)).thenReturn(Optional.of(existing));

        Transaction result = transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                new BigDecimal("100.00"), "USD", "Dup", Transaction.Channel.WEB, correlationId);

        assertThat(result.getId()).isEqualTo(existing.getId());
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Cannot transfer to same account")
    void testSameAccountTransfer() {
        String correlationId = UUID.randomUUID().toString();

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(false);
        when(accountRepository.findByIdForUpdate(sourceAccount.getId())).thenReturn(Optional.of(sourceAccount));

        assertThatThrownBy(() -> transactionService.processTransfer(
                sourceAccount.getId(), sourceAccount.getId(),
                new BigDecimal("100.00"), "USD", "Self", Transaction.Channel.WEB, correlationId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("same account");
    }

    @Test
    @DisplayName("Currency mismatch raises business exception")
    void testCurrencyMismatch() {
        String correlationId = UUID.randomUUID().toString();

        when(transactionRepository.existsByCorrelationId(correlationId)).thenReturn(false);
        when(accountRepository.findByIdForUpdate(sourceAccount.getId())).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(destAccount.getId())).thenReturn(Optional.of(destAccount));

        assertThatThrownBy(() -> transactionService.processTransfer(
                sourceAccount.getId(), destAccount.getId(),
                new BigDecimal("100.00"), "EUR", "Wrong currency", Transaction.Channel.WEB, correlationId))
                .isInstanceOf(BusinessException.class);
    }
}
