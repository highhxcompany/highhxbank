package com.enterprise.banking.util;

import org.apache.commons.codec.binary.Base32;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;

@Component
public class TotpUtil {

    private static final int TIME_STEP = 30;
    private static final int CODE_DIGITS = 6;
    private static final int WINDOW = 1;
    private static final String HMAC_ALGORITHM = "HmacSHA1";
    private static final Base32 BASE32 = new Base32();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String generateSecret() {
        byte[] buffer = new byte[20];
        SECURE_RANDOM.nextBytes(buffer);
        return BASE32.encodeToString(buffer).replace("=", "");
    }

    public boolean verify(String secret, String code) {
        if (secret == null || code == null || code.length() != CODE_DIGITS) return false;
        long currentStep = Instant.now().getEpochSecond() / TIME_STEP;
        for (int i = -WINDOW; i <= WINDOW; i++) {
            if (generateCode(secret, currentStep + i).equals(code)) return true;
        }
        return false;
    }

    public String generateQrCodeUri(String email, String secret) {
        return String.format("otpauth://totp/EnterpriseBanking%%3A%s?secret=%s&issuer=EnterpriseBanking&algorithm=SHA1&digits=6&period=30",
                email, secret);
    }

    private String generateCode(String secret, long step) {
        try {
            byte[] key = BASE32.decode(secret.toUpperCase());
            byte[] stepBytes = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(stepBytes);
            int offset = hash[hash.length - 1] & 0x0F;
            int code = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            return String.format("%0" + CODE_DIGITS + "d", code % (int) Math.pow(10, CODE_DIGITS));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("TOTP generation failed", e);
        }
    }
}
