package com.enterprise.banking.exception;
public class SecurityException extends BankingException {
    public SecurityException(String message) { super(message, "SECURITY_VIOLATION"); }
}
