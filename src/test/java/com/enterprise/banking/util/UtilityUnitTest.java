package com.enterprise.banking.util;

import com.enterprise.banking.model.User;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class UtilityUnitTest {

    private TotpUtil totpUtil;
    private JwtUtil jwtUtil;
    private AccountNumberGenerator accountNumberGenerator;
    private IbanGenerator ibanGenerator;

    @BeforeEach
    void setUp() {
        totpUtil = new TotpUtil();
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret",
                "TestSecretKeyForJWTTokenGenerationInBankingSystemTesting2024VeryLongAtLeast256Bits");
        ReflectionTestUtils.setField(jwtUtil, "expiration", 3600000L);
        accountNumberGenerator = new AccountNumberGenerator();
        ibanGenerator = new IbanGenerator();
    }

    @Nested
    @DisplayName("TOTP Utility Tests")
    class TotpTests {

        @Test
        @DisplayName("Generated secret is non-blank and base32 encoded")
        void testSecretGeneration() {
            String secret = totpUtil.generateSecret();
            assertThat(secret).isNotBlank();
            assertThat(secret).matches("[A-Z2-7]+");
        }

        @Test
        @DisplayName("Different secrets generated each call")
        void testSecretUniqueness() {
            String s1 = totpUtil.generateSecret();
            String s2 = totpUtil.generateSecret();
            assertThat(s1).isNotEqualTo(s2);
        }

        @Test
        @DisplayName("QR code URI has correct format")
        void testQrCodeUri() {
            String uri = totpUtil.generateQrCodeUri("user@example.com", "MYSECRET");
            assertThat(uri).startsWith("otpauth://totp/");
            assertThat(uri).contains("MYSECRET");
            assertThat(uri).contains("EnterpriseBanking");
        }

        @Test
        @DisplayName("Null code returns false")
        void testNullCode() {
            assertThat(totpUtil.verify("JBSWY3DPEHPK3PXP", null)).isFalse();
        }

        @Test
        @DisplayName("Wrong-length code returns false")
        void testWrongLengthCode() {
            assertThat(totpUtil.verify("JBSWY3DPEHPK3PXP", "12345")).isFalse();
            assertThat(totpUtil.verify("JBSWY3DPEHPK3PXP", "1234567")).isFalse();
        }
    }

    @Nested
    @DisplayName("JWT Utility Tests")
    class JwtTests {

        @Test
        @DisplayName("Generated token is valid")
        void testTokenGeneration() {
            User user = buildUser();
            String token = jwtUtil.generateToken(user, Map.of());
            assertThat(token).isNotBlank();
            assertThat(jwtUtil.isTokenValid(token)).isTrue();
        }

        @Test
        @DisplayName("Subject matches user ID")
        void testSubjectExtraction() {
            User user = buildUser();
            String token = jwtUtil.generateToken(user, Map.of());
            assertThat(jwtUtil.extractSubject(token)).isEqualTo(user.getId().toString());
        }

        @Test
        @DisplayName("Invalid token returns false")
        void testInvalidToken() {
            assertThat(jwtUtil.isTokenValid("this.is.invalid")).isFalse();
            assertThat(jwtUtil.isTokenValid("")).isFalse();
        }

        @Test
        @DisplayName("Tampered token is rejected")
        void testTamperedToken() {
            User user = buildUser();
            String token = jwtUtil.generateToken(user, Map.of());
            String tampered = token.substring(0, token.length() - 10) + "XXXXXXXXXX";
            assertThat(jwtUtil.isTokenValid(tampered)).isFalse();
        }

        private User buildUser() {
            User user = new User();
            user.setId(UUID.randomUUID());
            user.setUsername("jwtuser");
            user.setEmail("jwt@example.com");
            user.setStatus(User.UserStatus.ACTIVE);
            user.setKycStatus(User.KycStatus.APPROVED);
            user.setRoles(Set.of(User.UserRole.ROLE_CUSTOMER));
            return user;
        }
    }

    @Nested
    @DisplayName("Account Number Generator Tests")
    class AccountNumberTests {

        @Test
        @DisplayName("Generated account numbers are unique")
        void testUniqueness() {
            Set<String> generated = new java.util.HashSet<>();
            for (int i = 0; i < 100; i++) {
                generated.add(accountNumberGenerator.generate());
            }
            assertThat(generated).hasSize(100);
        }

        @Test
        @DisplayName("Account number has correct length")
        void testLength() {
            String number = accountNumberGenerator.generate();
            assertThat(number).hasSizeGreaterThanOrEqualTo(10);
        }

        @Test
        @DisplayName("Account number contains only digits")
        void testDigitsOnly() {
            String number = accountNumberGenerator.generate();
            assertThat(number).matches("[0-9]+");
        }
    }

    @Nested
    @DisplayName("IBAN Generator Tests")
    class IbanTests {

        @Test
        @DisplayName("Generated IBAN starts with country code")
        void testIbanFormat() {
            String iban = ibanGenerator.generate("12345678", "USD");
            assertThat(iban).startsWith("GB");
        }

        @Test
        @DisplayName("Generated IBAN has correct length")
        void testIbanLength() {
            String iban = ibanGenerator.generate("12345678", "USD");
            assertThat(iban).hasSizeBetween(15, 34);
        }

        @Test
        @DisplayName("Different accounts produce different IBANs")
        void testIbanUniqueness() {
            String iban1 = ibanGenerator.generate("12345678", "USD");
            String iban2 = ibanGenerator.generate("87654321", "USD");
            assertThat(iban1).isNotEqualTo(iban2);
        }
    }
}
