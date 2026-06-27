package com.enterprise.banking.exception;

public class BankingException extends RuntimeException {
    private final String errorCode;
    public BankingException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }
    public String getErrorCode() { return errorCode; }
}
