package com.enterprise.banking.service;

import com.enterprise.banking.exception.*;
import com.enterprise.banking.model.SecurityToken;
import com.enterprise.banking.model.User;
import com.enterprise.banking.repository.SecurityTokenRepository;
import com.enterprise.banking.repository.UserRepository;
import com.enterprise.banking.util.JwtUtil;
import com.enterprise.banking.util.TotpUtil;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityService {

    private final UserRepository userRepository;
    private final SecurityTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TotpUtil totpUtil;
    private final AuditService auditService;
    private final MeterRegistry meterRegistry;
    private final RedisTemplate<String, String> redisTemplate;

    @Value("${banking.security.jwt.expiration:3600000}")
    private long jwtExpiration;

    @Value("${banking.security.jwt.refresh-expiration:86400000}")
    private long refreshExpiration;

    @Value("${banking.security.rate-limit.requests-per-minute:100}")
    private int rateLimit;

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_DURATION_MINUTES = 30;

    @Transactional
    public AuthResult authenticate(String username, String password, String mfaCode,
                                    String ipAddress, String deviceFingerprint) {
        if (isRateLimited("auth:" + ipAddress)) {
            throw new RateLimitException("Too many authentication attempts from IP: " + ipAddress);
        }

        User user = userRepository.findByUsernameAndDeletedFalse(username)
                .orElseGet(() -> userRepository.findByEmailAndDeletedFalse(username)
                        .orElseThrow(() -> {
                            auditService.logFailure("LOGIN_FAILED", "User", null, "User not found: " + username);
                            return new AuthenticationException("Invalid credentials");
                        }));

        if (user.isAccountLocked()) {
            auditService.logFailure("LOGIN_BLOCKED", "User", user.getId().toString(), "Account locked");
            throw new AccountLockedException("Account is temporarily locked. Try again later.");
        }

        if (!User.UserStatus.ACTIVE.equals(user.getStatus())) {
            auditService.logFailure("LOGIN_BLOCKED", "User", user.getId().toString(),
                    "Account status: " + user.getStatus());
            throw new AuthenticationException("Account is not active");
        }

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            handleFailedLogin(user);
            meterRegistry.counter("banking.auth.failed", "reason", "invalid_password").increment();
            throw new AuthenticationException("Invalid credentials");
        }

        if (user.isMfaEnabled()) {
            if (mfaCode == null || mfaCode.isBlank()) {
                throw new MfaRequiredException("MFA code required");
            }
            if (!totpUtil.verify(user.getMfaSecret(), mfaCode)) {
                handleFailedLogin(user);
                meterRegistry.counter("banking.auth.failed", "reason", "invalid_mfa").increment();
                throw new AuthenticationException("Invalid MFA code");
            }
        }

        userRepository.resetFailedLoginAttempts(user.getId());

        user.setLastLoginAt(Instant.now());
        user.setLastLoginIp(ipAddress);
        userRepository.save(user);

        String familyId = UUID.randomUUID().toString();

        String accessToken = jwtUtil.generateToken(user, Map.of(
                "roles", user.getRoles(),
                "deviceFingerprint", deviceFingerprint != null ? deviceFingerprint : "",
                "ipAddress", ipAddress != null ? ipAddress : ""
        ));

        String refreshToken = UUID.randomUUID().toString();
        String refreshTokenHash = DigestUtils.sha256Hex(refreshToken);

        SecurityToken token = SecurityToken.builder()
                .userId(user.getId())
                .tokenHash(refreshTokenHash)
                .tokenType(SecurityToken.TokenType.REFRESH)
                .expiresAt(Instant.now().plusMillis(refreshExpiration))
                .ipAddress(ipAddress)
                .deviceFingerprint(deviceFingerprint)
                .familyId(familyId)
                .build();

        tokenRepository.save(token);

        meterRegistry.counter("banking.auth.success").increment();
        auditService.log("LOGIN_SUCCESS", "User", user.getId().toString(), null, "Login from: " + ipAddress);

        log.info("User {} authenticated successfully from IP: {}", username, ipAddress);

        return new AuthResult(accessToken, refreshToken, jwtExpiration / 1000, user);
    }

    @Transactional
    public AuthResult refreshToken(String refreshToken, String ipAddress) {
        String tokenHash = DigestUtils.sha256Hex(refreshToken);

        SecurityToken storedToken = tokenRepository.findByTokenHashAndTokenType(
                tokenHash, SecurityToken.TokenType.REFRESH)
                .orElseThrow(() -> new AuthenticationException("Invalid refresh token"));

        if (!storedToken.isValid()) {
            if (storedToken.isExpired()) {
                throw new AuthenticationException("Refresh token expired");
            }
            tokenRepository.revokeTokenFamily(storedToken.getFamilyId(), Instant.now());
            auditService.logCritical("TOKEN_REUSE_DETECTED", "SecurityToken",
                    storedToken.getId().toString(), "Token reuse attack detected");
            throw new com.enterprise.banking.exception.SecurityException("Token reuse detected. All sessions invalidated.");
        }

        storedToken.setUsedAt(Instant.now());
        storedToken.setRevokedAt(Instant.now());
        storedToken.setRevokedReason("Rotated");
        tokenRepository.save(storedToken);

        User user = userRepository.findById(storedToken.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!user.isActive()) {
            throw new AuthenticationException("Account is not active");
        }

        String newAccessToken = jwtUtil.generateToken(user, Map.of("roles", user.getRoles()));
        String newRefreshToken = UUID.randomUUID().toString();
        String newRefreshTokenHash = DigestUtils.sha256Hex(newRefreshToken);

        SecurityToken newToken = SecurityToken.builder()
                .userId(user.getId())
                .tokenHash(newRefreshTokenHash)
                .tokenType(SecurityToken.TokenType.REFRESH)
                .expiresAt(Instant.now().plusMillis(refreshExpiration))
                .ipAddress(ipAddress)
                .familyId(storedToken.getFamilyId())
                .rotationCounter(storedToken.getRotationCounter() + 1)
                .build();

        tokenRepository.save(newToken);

        return new AuthResult(newAccessToken, newRefreshToken, jwtExpiration / 1000, user);
    }

    @Transactional
    public void logout(String refreshToken, UUID userId) {
        String tokenHash = DigestUtils.sha256Hex(refreshToken);
        tokenRepository.revokeAllUserTokens(userId, SecurityToken.TokenType.REFRESH,
                Instant.now(), "User logout");
        auditService.log("LOGOUT", "User", userId.toString(), null, null);
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            auditService.logFailure("PASSWORD_CHANGE_FAILED", "User", userId.toString(), "Invalid current password");
            throw new AuthenticationException("Invalid current password");
        }

        validatePasswordStrength(newPassword);

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(Instant.now());
        userRepository.save(user);

        tokenRepository.revokeAllUserTokens(userId, SecurityToken.TokenType.REFRESH,
                Instant.now(), "Password changed");

        auditService.log("PASSWORD_CHANGED", "User", userId.toString(), null, null);
    }

    @Transactional
    public MfaSetupResult setupMfa(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String secret = totpUtil.generateSecret();
        String qrCodeUri = totpUtil.generateQrCodeUri(user.getEmail(), secret);

        user.setMfaSecret(secret);
        userRepository.save(user);

        auditService.log("MFA_SETUP_INITIATED", "User", userId.toString(), null, null);
        return new MfaSetupResult(secret, qrCodeUri);
    }

    @Transactional
    public void enableMfa(UUID userId, String totpCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (user.getMfaSecret() == null) {
            throw new BusinessException("MFA not set up");
        }

        if (!totpUtil.verify(user.getMfaSecret(), totpCode)) {
            throw new AuthenticationException("Invalid TOTP code");
        }

        user.setMfaEnabled(true);
        userRepository.save(user);

        auditService.log("MFA_ENABLED", "User", userId.toString(), null, null);
    }

    @Transactional
    public void disableMfa(UUID userId, String password, String totpCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new AuthenticationException("Invalid password");
        }

        if (!totpUtil.verify(user.getMfaSecret(), totpCode)) {
            throw new AuthenticationException("Invalid TOTP code");
        }

        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        userRepository.save(user);

        auditService.log("MFA_DISABLED", "User", userId.toString(), null, null);
    }

    public boolean checkRateLimit(String key) {
        return !isRateLimited(key);
    }

    private boolean isRateLimited(String key) {
        String redisKey = "ratelimit:" + key;
        Long count = redisTemplate.opsForValue().increment(redisKey);
        if (count == 1) {
            redisTemplate.expire(redisKey, 1, TimeUnit.MINUTES);
        }
        return count != null && count > rateLimit;
    }

    private void handleFailedLogin(User user) {
        userRepository.incrementFailedLoginAttempts(user.getId());

        if (user.getFailedLoginAttempts() + 1 >= MAX_FAILED_ATTEMPTS) {
            user.setAccountLockedUntil(Instant.now().plus(Duration.ofMinutes(LOCK_DURATION_MINUTES)));
            userRepository.save(user);
            auditService.logCritical("ACCOUNT_LOCKED", "User", user.getId().toString(),
                    "Account locked due to excessive failed login attempts");
            log.warn("Account locked for user: {} after {} failed attempts",
                    user.getUsername(), MAX_FAILED_ATTEMPTS);
        }
    }

    private void validatePasswordStrength(String password) {
        if (password.length() < 12) {
            throw new BusinessException("Password must be at least 12 characters");
        }
        if (!password.matches(".*[A-Z].*")) {
            throw new BusinessException("Password must contain uppercase letter");
        }
        if (!password.matches(".*[a-z].*")) {
            throw new BusinessException("Password must contain lowercase letter");
        }
        if (!password.matches(".*[0-9].*")) {
            throw new BusinessException("Password must contain a digit");
        }
        if (!password.matches(".*[!@#$%^&*()_+\\-=\\[\\]{};':\"\\\\|,.<>\\/?].*")) {
            throw new BusinessException("Password must contain a special character");
        }
    }

    public record AuthResult(String accessToken, String refreshToken, long expiresIn, User user) {}
    public record MfaSetupResult(String secret, String qrCodeUri) {}
}
