package com.enterprise.banking.exception;
public class FraudException extends BankingException {
    public FraudException(String message) { super(message, "FRAUD_DETECTED"); }
}
