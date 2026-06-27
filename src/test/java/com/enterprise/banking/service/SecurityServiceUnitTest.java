package com.enterprise.banking.service;

import com.enterprise.banking.exception.*;
import com.enterprise.banking.model.*;
import com.enterprise.banking.repository.*;
import com.enterprise.banking.util.JwtUtil;
import com.enterprise.banking.util.TotpUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SecurityServiceUnitTest {

    @Mock UserRepository userRepository;
    @Mock SecurityTokenRepository tokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtUtil jwtUtil;
    @Mock TotpUtil totpUtil;
    @Mock AuditService auditService;
    @Mock io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @Mock RedisTemplate<String, String> redisTemplate;
    @Mock ValueOperations<String, String> valueOperations;

    @InjectMocks SecurityService securityService;

    private User activeUser;

    @BeforeEach
    void setUp() {
        activeUser = new User();
        activeUser.setId(UUID.randomUUID());
        activeUser.setUsername("testuser");
        activeUser.setEmail("test@example.com");
        activeUser.setPasswordHash("$2a$12$hashedpassword");
        activeUser.setStatus(User.UserStatus.ACTIVE);
        activeUser.setKycStatus(User.KycStatus.APPROVED);
        activeUser.setRoles(Set.of(User.UserRole.ROLE_CUSTOMER));
        activeUser.setMfaEnabled(false);
        activeUser.setFailedLoginAttempts(0);
        activeUser.setDeleted(false);

        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(valueOperations.increment(anyString())).thenReturn(1L);
        lenient().when(redisTemplate.expire(anyString(), anyLong(), any())).thenReturn(true);

        io.micrometer.core.instrument.Counter mockCounter = mock(io.micrometer.core.instrument.Counter.class);
        lenient().when(meterRegistry.counter(anyString(), any(String[].class))).thenReturn(mockCounter);
        lenient().when(meterRegistry.counter(anyString())).thenReturn(mockCounter);
    }

    @Test
    @DisplayName("Successful authentication returns tokens")
    void testSuccessfulAuthentication() {
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("password", activeUser.getPasswordHash())).thenReturn(true);
        when(jwtUtil.generateToken(any(), any())).thenReturn("jwt-access-token");
        when(userRepository.save(any())).thenReturn(activeUser);
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SecurityService.AuthResult result = securityService.authenticate(
                "testuser", "password", null, "127.0.0.1", "device-fp");

        assertThat(result.accessToken()).isEqualTo("jwt-access-token");
        assertThat(result.refreshToken()).isNotBlank();
        assertThat(result.user().getId()).isEqualTo(activeUser.getId());
    }

    @Test
    @DisplayName("Wrong password increments failed attempts")
    void testWrongPasswordIncrementsAttempts() {
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("wrongpassword", activeUser.getPasswordHash())).thenReturn(false);

        assertThatThrownBy(() -> securityService.authenticate(
                "testuser", "wrongpassword", null, "127.0.0.1", null))
                .isInstanceOf(AuthenticationException.class);

        verify(userRepository).incrementFailedLoginAttempts(activeUser.getId());
    }

    @Test
    @DisplayName("Locked account throws AccountLockedException")
    void testLockedAccount() {
        activeUser.setAccountLockedUntil(Instant.now().plusSeconds(3600));
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> securityService.authenticate(
                "testuser", "password", null, "127.0.0.1", null))
                .isInstanceOf(AccountLockedException.class);
    }

    @Test
    @DisplayName("MFA required when enabled but code missing")
    void testMfaRequired() {
        activeUser.setMfaEnabled(true);
        activeUser.setMfaSecret("TOTP_SECRET");
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("password", activeUser.getPasswordHash())).thenReturn(true);

        assertThatThrownBy(() -> securityService.authenticate(
                "testuser", "password", null, "127.0.0.1", null))
                .isInstanceOf(MfaRequiredException.class);
    }

    @Test
    @DisplayName("Invalid MFA code throws AuthenticationException")
    void testInvalidMfaCode() {
        activeUser.setMfaEnabled(true);
        activeUser.setMfaSecret("TOTP_SECRET");
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("password", activeUser.getPasswordHash())).thenReturn(true);
        when(totpUtil.verify("TOTP_SECRET", "000000")).thenReturn(false);

        assertThatThrownBy(() -> securityService.authenticate(
                "testuser", "password", "000000", "127.0.0.1", null))
                .isInstanceOf(AuthenticationException.class)
                .hasMessageContaining("MFA");
    }

    @Test
    @DisplayName("Suspended account cannot login")
    void testSuspendedAccountCannotLogin() {
        activeUser.setStatus(User.UserStatus.SUSPENDED);
        when(userRepository.findByUsernameAndDeletedFalse("testuser")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> securityService.authenticate(
                "testuser", "password", null, "127.0.0.1", null))
                .isInstanceOf(AuthenticationException.class)
                .hasMessageContaining("not active");
    }

    @Test
    @DisplayName("Refresh token reuse triggers family revocation")
    void testRefreshTokenReuseTriggersRevocation() {
        String refreshToken = "old-refresh-token";
        String tokenHash = org.apache.commons.codec.digest.DigestUtils.sha256Hex(refreshToken);

        SecurityToken storedToken = new SecurityToken();
        storedToken.setId(UUID.randomUUID());
        storedToken.setUserId(activeUser.getId());
        storedToken.setTokenHash(tokenHash);
        storedToken.setTokenType(SecurityToken.TokenType.REFRESH);
        storedToken.setExpiresAt(Instant.now().plusSeconds(3600));
        storedToken.setUsedAt(Instant.now().minusSeconds(60));
        storedToken.setFamilyId(UUID.randomUUID().toString());

        when(tokenRepository.findByTokenHashAndTokenType(tokenHash, SecurityToken.TokenType.REFRESH))
                .thenReturn(Optional.of(storedToken));

        assertThatThrownBy(() -> securityService.refreshToken(refreshToken, "127.0.0.1"))
                .isInstanceOf(com.enterprise.banking.exception.SecurityException.class);

        verify(tokenRepository).revokeTokenFamily(eq(storedToken.getFamilyId()), any());
    }
}
