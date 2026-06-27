package com.enterprise.banking.exception;
public class InsufficientFundsException extends BankingException {
    public InsufficientFundsException(String message) { super(message, "INSUFFICIENT_FUNDS"); }
}
