package com.enterprise.banking;

import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.*;
import com.enterprise.banking.service.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Transactional
class BankingPlatformIntegrationTest {

    @Autowired UserService userService;
    @Autowired AccountService accountService;
    @Autowired TransactionService transactionService;
    @Autowired SecurityService securityService;
    @Autowired FraudDetectionService fraudDetectionService;
    @Autowired InterestService interestService;
    @Autowired LedgerService ledgerService;
    @Autowired ComplianceService complianceService;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private User testUser;
    private Account checkingAccount;
    private Account savingsAccount;

    @BeforeEach
    void setUp() {
        testUser = userService.register(
                "testuser_" + UUID.randomUUID().toString().substring(0, 8),
                "test_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com",
                "SecureP@ssw0rd123",
                "Test", "User", "+14155550100", null);

        complianceService.updateKycStatus(testUser.getId(), User.KycStatus.APPROVED, "Auto-approved for test");
        userService.updateStatus(testUser.getId(), User.UserStatus.ACTIVE);

        testUser = userRepository.findById(testUser.getId()).orElseThrow();

        checkingAccount = accountService.createAccount(
                testUser.getId(), Account.AccountType.CHECKING,
                "USD", new BigDecimal("5000.00"), "CHK001");

        savingsAccount = accountService.createAccount(
                testUser.getId(), Account.AccountType.SAVINGS,
                "USD", new BigDecimal("10000.00"), "SAV001");
    }

    @Test
    @Order(1)
    @DisplayName("User registration and KYC flow")
    void testUserRegistrationAndKyc() {
        assertThat(testUser).isNotNull();
        assertThat(testUser.getId()).isNotNull();
        assertThat(testUser.getStatus()).isEqualTo(User.UserStatus.ACTIVE);
        assertThat(testUser.getKycStatus()).isEqualTo(User.KycStatus.APPROVED);
        assertThat(testUser.getRoles()).contains(User.UserRole.ROLE_CUSTOMER);
    }

    @Test
    @Order(2)
    @DisplayName("Account creation with correct initial balance")
    void testAccountCreation() {
        assertThat(checkingAccount.getAccountNumber()).isNotBlank();
        assertThat(checkingAccount.getIban()).isNotBlank();
        assertThat(checkingAccount.getBalance()).isEqualByComparingTo("5000.00");
        assertThat(checkingAccount.getAvailableBalance()).isEqualByComparingTo("5000.00");
        assertThat(checkingAccount.getStatus()).isEqualTo(Account.AccountStatus.ACTIVE);
        assertThat(checkingAccount.getCurrency()).isEqualTo("USD");

        assertThat(savingsAccount.getInterestRate()).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    @Order(3)
    @DisplayName("Fund transfer with ACID guarantee")
    void testFundTransfer() {
        BigDecimal transferAmount = new BigDecimal("1000.00");

        Transaction txn = transactionService.processTransfer(
                checkingAccount.getId(), savingsAccount.getId(),
                transferAmount, "USD", "Test transfer",
                Transaction.Channel.WEB, UUID.randomUUID().toString());

        assertThat(txn.getStatus()).isEqualTo(Transaction.TransactionStatus.COMPLETED);
        assertThat(txn.getReferenceNumber()).isNotBlank();
        assertThat(txn.isLedgerPosted()).isTrue();

        Account updatedChecking = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        Account updatedSavings = accountRepository.findById(savingsAccount.getId()).orElseThrow();

        BigDecimal expectedFee = transferAmount.multiply(new BigDecimal("0.001"));
        BigDecimal expectedCheckingBalance = new BigDecimal("5000.00")
                .subtract(transferAmount).subtract(expectedFee);
        BigDecimal expectedSavingsBalance = new BigDecimal("10000.00").add(transferAmount);

        assertThat(updatedChecking.getBalance()).isEqualByComparingTo(expectedCheckingBalance);
        assertThat(updatedSavings.getBalance()).isEqualByComparingTo(expectedSavingsBalance);
    }

    @Test
    @Order(4)
    @DisplayName("Insufficient funds raises correct exception")
    void testInsufficientFunds() {
        BigDecimal excessiveAmount = new BigDecimal("999999.00");

        assertThatThrownBy(() -> transactionService.processTransfer(
                checkingAccount.getId(), savingsAccount.getId(),
                excessiveAmount, "USD", "Should fail",
                Transaction.Channel.WEB, UUID.randomUUID().toString()))
                .isInstanceOf(com.enterprise.banking.exception.InsufficientFundsException.class);
    }

    @Test
    @Order(5)
    @DisplayName("Transaction reversal restores balances")
    void testTransactionReversal() {
        BigDecimal amount = new BigDecimal("500.00");
        Transaction txn = transactionService.processTransfer(
                checkingAccount.getId(), savingsAccount.getId(),
                amount, "USD", "Reversible transfer",
                Transaction.Channel.WEB, UUID.randomUUID().toString());

        BigDecimal feeAmount = txn.getFeeAmount();
        Account beforeReversal = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        BigDecimal balanceAfterTransfer = beforeReversal.getBalance();

        Transaction reversal = transactionService.reverseTransaction(txn.getId(), "Test reversal");

        assertThat(reversal.getStatus()).isEqualTo(Transaction.TransactionStatus.COMPLETED);
        assertThat(reversal.getTransactionType()).isEqualTo(Transaction.TransactionType.REVERSAL);

        Account afterReversal = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        assertThat(afterReversal.getBalance())
                .isEqualByComparingTo(balanceAfterTransfer.add(amount).add(feeAmount));
    }

    @Test
    @Order(6)
    @DisplayName("Deposit increases balance correctly")
    void testDeposit() {
        BigDecimal depositAmount = new BigDecimal("2000.00");
        BigDecimal balanceBefore = checkingAccount.getBalance();

        Transaction txn = transactionService.processDeposit(
                checkingAccount.getId(), depositAmount, "USD",
                "Cash deposit", Transaction.Channel.BRANCH);

        assertThat(txn.getStatus()).isEqualTo(Transaction.TransactionStatus.COMPLETED);

        Account updated = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        assertThat(updated.getBalance()).isEqualByComparingTo(balanceBefore.add(depositAmount));
    }

    @Test
    @Order(7)
    @DisplayName("Account freeze prevents transactions")
    void testAccountFreeze() {
        accountService.freeze(checkingAccount.getId(), "Suspicious activity");

        Account frozen = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        assertThat(frozen.getStatus()).isEqualTo(Account.AccountStatus.FROZEN);

        assertThatThrownBy(() -> transactionService.processWithdrawal(
                frozen.getId(), new BigDecimal("100.00"), "USD",
                "Should fail", Transaction.Channel.WEB))
                .isInstanceOf(com.enterprise.banking.exception.BusinessException.class);

        accountService.unfreeze(checkingAccount.getId());
        Account unfrozen = accountRepository.findById(checkingAccount.getId()).orElseThrow();
        assertThat(unfrozen.getStatus()).isEqualTo(Account.AccountStatus.ACTIVE);
    }

    @Test
    @Order(8)
    @DisplayName("Idempotency prevents duplicate transactions")
    void testIdempotency() {
        String correlationId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("250.00");

        Transaction first = transactionService.processTransfer(
                checkingAccount.getId(), savingsAccount.getId(),
                amount, "USD", "First", Transaction.Channel.WEB, correlationId);

        Transaction duplicate = transactionService.processTransfer(
                checkingAccount.getId(), savingsAccount.getId(),
                amount, "USD", "Duplicate", Transaction.Channel.WEB, correlationId);

        assertThat(first.getId()).isEqualTo(duplicate.getId());
        assertThat(first.getReferenceNumber()).isEqualTo(duplicate.getReferenceNumber());
    }

    @Test
    @Order(9)
    @DisplayName("Interest calculation accuracy")
    void testInterestCalculation() {
        BigDecimal principal = new BigDecimal("10000.00");
        BigDecimal rate = new BigDecimal("0.05");

        BigDecimal simpleInterest = interestService.calculateSimpleInterest(principal, rate, 365);
        assertThat(simpleInterest).isEqualByComparingTo("500.0000");

        BigDecimal compoundInterest = interestService.calculateCompoundInterest(
                principal, rate, 365, InterestAccrual.CompoundFrequency.MONTHLY);
        assertThat(compoundInterest).isGreaterThan(simpleInterest);

        BigDecimal ear = interestService.calculateEffectiveAnnualRate(
                rate, InterestAccrual.CompoundFrequency.MONTHLY);
        assertThat(ear).isGreaterThan(rate);
    }

    @Test
    @Order(10)
    @DisplayName("Ledger double-entry is always balanced")
    void testLedgerDoubleEntry() {
        Transaction txn = transactionService.processDeposit(
                checkingAccount.getId(), new BigDecimal("1000.00"),
                "USD", "Balance test deposit", Transaction.Channel.BRANCH);

        var entries = ledgerService.getTransactionEntries(txn.getId());
        assertThat(entries).isNotEmpty();
        assertThat(entries.size() % 2).isEqualTo(0);

        BigDecimal totalDebits = entries.stream()
                .filter(e -> e.getEntryType() == com.enterprise.banking.model.LedgerEntry.EntryType.DEBIT)
                .map(com.enterprise.banking.model.LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = entries.stream()
                .filter(e -> e.getEntryType() == com.enterprise.banking.model.LedgerEntry.EntryType.CREDIT)
                .map(com.enterprise.banking.model.LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(totalDebits).isEqualByComparingTo(totalCredits);
    }

    @Test
    @Order(11)
    @DisplayName("Fraud detection returns a score")
    void testFraudDetection() {
        Transaction txn = Transaction.builder()
                .referenceNumber(UUID.randomUUID().toString())
                .correlationId(UUID.randomUUID().toString())
                .sourceAccount(checkingAccount)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .transactionType(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.PENDING)
                .channel(Transaction.Channel.WEB)
                .feeAmount(BigDecimal.ZERO)
                .build();

        txn = transactionRepository.save(txn);
        double score = fraudDetectionService.assess(txn, checkingAccount);

        assertThat(score).isBetween(0.0, 1.0);
    }

    @Test
    @Order(12)
    @DisplayName("AML check flags large transactions")
    void testAmlCheck() {
        BigDecimal largeAmount = new BigDecimal("15000.00");

        transactionService.processDeposit(checkingAccount.getId(), largeAmount,
                "USD", "Large deposit", Transaction.Channel.BRANCH);

        Transaction latestDeposit = transactionRepository
                .findByAccountIdAndDateRange(checkingAccount.getId(),
                        java.time.Instant.now().minusSeconds(10),
                        java.time.Instant.now())
                .stream().findFirst().orElseThrow();

        assertThat(latestDeposit.isComplianceChecked()).isTrue();
    }
}
