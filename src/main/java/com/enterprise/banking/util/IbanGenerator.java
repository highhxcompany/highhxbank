package com.enterprise.banking.util;

import org.springframework.stereotype.Component;

import java.math.BigInteger;

@Component
public class IbanGenerator {

    private static final String COUNTRY_CODE = "GB";
    private static final String BANK_CODE = "ENTB";
    private static final String SORT_CODE = "200000";

    public String generate(String accountNumber, String currency) {
        String bban = BANK_CODE + SORT_CODE + padAccount(accountNumber);
        String rearranged = bban + COUNTRY_CODE + "00";
        String numericString = toNumeric(rearranged);
        int checkDigits = 98 - new BigInteger(numericString).mod(BigInteger.valueOf(97)).intValue();
        return COUNTRY_CODE + String.format("%02d", checkDigits) + bban;
    }

    private String padAccount(String accountNumber) {
        return accountNumber.length() >= 8
                ? accountNumber.substring(accountNumber.length() - 8)
                : String.format("%08d", Long.parseLong(accountNumber));
    }

    private String toNumeric(String input) {
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            if (Character.isLetter(c)) {
                sb.append(c - 'A' + 10);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
