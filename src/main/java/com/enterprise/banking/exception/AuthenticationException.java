package com.enterprise.banking.exception;
public class AuthenticationException extends BankingException {
    public AuthenticationException(String message) { super(message, "AUTHENTICATION_FAILED"); }
}
