package com.enterprise.banking.util;

import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.time.Instant;

@Component
public class AccountNumberGenerator {

    private static final String BANK_CODE = "ENTB";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String generate() {
        long timestamp = Instant.now().toEpochMilli() % 1_000_000_000L;
        int random = SECURE_RANDOM.nextInt(9000) + 1000;
        String raw = String.format("%09d%04d", timestamp, random);
        int checkDigit = computeCheckDigit(raw);
        return raw + checkDigit;
    }

    private int computeCheckDigit(String number) {
        int sum = 0;
        boolean alternate = false;
        for (int i = number.length() - 1; i >= 0; i--) {
            int digit = number.charAt(i) - '0';
            if (alternate) {
                digit *= 2;
                if (digit > 9) digit -= 9;
            }
            sum += digit;
            alternate = !alternate;
        }
        return (10 - (sum % 10)) % 10;
    }
}
