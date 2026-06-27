package com.enterprise.banking.service;

import com.enterprise.banking.exception.BusinessException;
import com.enterprise.banking.exception.ComplianceException;
import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.UserRepository;
import com.enterprise.banking.util.AccountNumberGenerator;
import com.enterprise.banking.util.IbanGenerator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountServiceUnitTest {

    @Mock AccountRepository accountRepository;
    @Mock UserRepository userRepository;
    @Mock AccountNumberGenerator accountNumberGenerator;
    @Mock IbanGenerator ibanGenerator;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock AuditService auditService;
    @Mock io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @Mock LimitService limitService;

    @InjectMocks AccountService accountService;

    private User activeUser;

    @BeforeEach
    void setUp() {
        activeUser = new User();
        activeUser.setId(UUID.randomUUID());
        activeUser.setUsername("activeuser");
        activeUser.setEmail("active@example.com");
        activeUser.setStatus(User.UserStatus.ACTIVE);
        activeUser.setKycStatus(User.KycStatus.APPROVED);
        activeUser.setRoles(Set.of(User.UserRole.ROLE_CUSTOMER));
        activeUser.setDeleted(false);

        io.micrometer.core.instrument.Counter mockCounter = mock(io.micrometer.core.instrument.Counter.class);
        lenient().when(meterRegistry.counter(anyString(), any(String[].class))).thenReturn(mockCounter);
    }

    @Test
    @DisplayName("Creates account with correct defaults")
    void testCreateAccount() {
        when(userRepository.findById(activeUser.getId())).thenReturn(Optional.of(activeUser));
        when(accountNumberGenerator.generate()).thenReturn("12345678901");
        when(ibanGenerator.generate(any(), any())).thenReturn("GB29ENTB20000012345678901");
        when(accountRepository.countByUserId(activeUser.getId())).thenReturn(0L);
        when(accountRepository.save(any())).thenAnswer(inv -> {
            Account a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        Account result = accountService.createAccount(
                activeUser.getId(), Account.AccountType.SAVINGS, "USD",
                new BigDecimal("1000.00"), "SAV001");

        assertThat(result.getAccountNumber()).isEqualTo("12345678901");
        assertThat(result.getIban()).isEqualTo("GB29ENTB20000012345678901");
        assertThat(result.getBalance()).isEqualByComparingTo("1000.00");
        assertThat(result.getStatus()).isEqualTo(Account.AccountStatus.ACTIVE);
        assertThat(result.getInterestRate()).isGreaterThan(BigDecimal.ZERO);
        verify(eventPublisher).publishEvent(any());
    }

    @Test
    @DisplayName("Rejects account creation without KYC approval")
    void testCreateAccountRequiresKyc() {
        activeUser.setKycStatus(User.KycStatus.IN_PROGRESS);
        when(userRepository.findById(activeUser.getId())).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> accountService.createAccount(
                activeUser.getId(), Account.AccountType.CHECKING, "USD", null, "CHK001"))
                .isInstanceOf(ComplianceException.class)
                .hasMessageContaining("KYC");
    }

    @Test
    @DisplayName("Rejects account creation for inactive user")
    void testCreateAccountRequiresActiveUser() {
        activeUser.setKycStatus(User.KycStatus.APPROVED);
        activeUser.setStatus(User.UserStatus.SUSPENDED);
        when(userRepository.findById(activeUser.getId())).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> accountService.createAccount(
                activeUser.getId(), Account.AccountType.CHECKING, "USD", null, "CHK001"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not active");
    }

    @Test
    @DisplayName("Cannot close account with non-zero balance")
    void testCannotCloseAccountWithBalance() {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setBalance(new BigDecimal("100.00"));
        account.setHoldAmount(BigDecimal.ZERO);
        account.setStatus(Account.AccountStatus.ACTIVE);

        when(accountRepository.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.close(account.getId(), "Test close"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("balance must be zero");
    }

    @Test
    @DisplayName("Hold placement reduces available balance")
    void testPlaceHold() {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setBalance(new BigDecimal("1000.00"));
        account.setAvailableBalance(new BigDecimal("1000.00"));
        account.setHoldAmount(BigDecimal.ZERO);
        account.setStatus(Account.AccountStatus.ACTIVE);

        when(accountRepository.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenReturn(account);

        accountService.placeHold(account.getId(), new BigDecimal("200.00"), "Test hold");

        assertThat(account.getHoldAmount()).isEqualByComparingTo("200.00");
        assertThat(account.getAvailableBalance()).isEqualByComparingTo("800.00");
        assertThat(account.getBalance()).isEqualByComparingTo("1000.00");
    }
}
