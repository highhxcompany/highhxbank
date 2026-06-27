package com.enterprise.banking.exception;
public class RateLimitException extends BankingException {
    public RateLimitException(String message) { super(message, "RATE_LIMITED"); }
}
