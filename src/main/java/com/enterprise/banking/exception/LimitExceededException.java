package com.enterprise.banking.exception;
public class LimitExceededException extends BankingException {
    public LimitExceededException(String message) { super(message, "LIMIT_EXCEEDED"); }
}
