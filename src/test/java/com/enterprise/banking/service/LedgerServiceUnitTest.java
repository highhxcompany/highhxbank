package com.enterprise.banking.service;

import com.enterprise.banking.exception.LedgerException;
import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.LedgerEntryRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LedgerServiceUnitTest {

    @Mock LedgerEntryRepository ledgerEntryRepository;
    @Mock AuditService auditService;

    @InjectMocks LedgerService ledgerService;

    private Account sourceAccount;
    private Account destAccount;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(UUID.randomUUID());

        sourceAccount = new Account();
        sourceAccount.setId(UUID.randomUUID());
        sourceAccount.setAccountNumber("SRC001");
        sourceAccount.setUser(user);

        destAccount = new Account();
        destAccount.setId(UUID.randomUUID());
        destAccount.setAccountNumber("DST001");
        destAccount.setUser(user);

        when(ledgerEntryRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Deposit creates balanced debit and credit entries")
    void testDepositCreatesBalancedEntries() {
        Transaction txn = buildTransaction(Transaction.TransactionType.DEPOSIT,
                new BigDecimal("1000.00"), null, destAccount);

        ledgerService.postTransaction(txn);

        verify(ledgerEntryRepository).saveAll(argThat(entries -> {
            List<LedgerEntry> list = (List<LedgerEntry>) entries;
            BigDecimal debits = list.stream()
                    .filter(e -> e.getEntryType() == LedgerEntry.EntryType.DEBIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal credits = list.stream()
                    .filter(e -> e.getEntryType() == LedgerEntry.EntryType.CREDIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return debits.compareTo(credits) == 0;
        }));
    }

    @Test
    @DisplayName("Transfer creates 4 entries (2 principal + 2 fee) when fee > 0")
    void testTransferWithFeeCreates4Entries() {
        Transaction txn = buildTransaction(Transaction.TransactionType.TRANSFER,
                new BigDecimal("500.00"), sourceAccount, destAccount);
        txn.setFeeAmount(new BigDecimal("0.50"));

        ledgerService.postTransaction(txn);

        verify(ledgerEntryRepository).saveAll(argThat(entries -> {
            List<LedgerEntry> list = (List<LedgerEntry>) entries;
            return list.size() == 4;
        }));
    }

    @Test
    @DisplayName("Transfer without fee creates 2 entries only")
    void testTransferWithoutFeeCreates2Entries() {
        Transaction txn = buildTransaction(Transaction.TransactionType.TRANSFER,
                new BigDecimal("500.00"), sourceAccount, destAccount);

        ledgerService.postTransaction(txn);

        verify(ledgerEntryRepository).saveAll(argThat(entries -> {
            List<LedgerEntry> list = (List<LedgerEntry>) entries;
            return list.size() == 2;
        }));
    }

    @Test
    @DisplayName("Withdrawal creates balanced entries")
    void testWithdrawalCreatesBalancedEntries() {
        Transaction txn = buildTransaction(Transaction.TransactionType.WITHDRAWAL,
                new BigDecimal("300.00"), sourceAccount, null);

        ledgerService.postTransaction(txn);

        verify(ledgerEntryRepository).saveAll(argThat(entries -> {
            List<LedgerEntry> list = (List<LedgerEntry>) entries;
            BigDecimal debits = list.stream()
                    .filter(e -> e.getEntryType() == LedgerEntry.EntryType.DEBIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal credits = list.stream()
                    .filter(e -> e.getEntryType() == LedgerEntry.EntryType.CREDIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return debits.compareTo(credits) == 0 && debits.compareTo(new BigDecimal("300.00")) == 0;
        }));
    }

    private Transaction buildTransaction(Transaction.TransactionType type, BigDecimal amount,
                                          Account source, Account dest) {
        Transaction txn = new Transaction();
        txn.setId(UUID.randomUUID());
        txn.setReferenceNumber(UUID.randomUUID().toString());
        txn.setTransactionType(type);
        txn.setAmount(amount);
        txn.setCurrency("USD");
        txn.setFeeAmount(BigDecimal.ZERO);
        txn.setDescription("Test");
        txn.setSourceAccount(source);
        txn.setDestinationAccount(dest);
        if (source != null) txn.setSourceAccountNumber(source.getAccountNumber());
        if (dest != null) txn.setDestinationAccountNumber(dest.getAccountNumber());
        return txn;
    }
}
