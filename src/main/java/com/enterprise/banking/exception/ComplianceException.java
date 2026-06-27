package com.enterprise.banking.exception;
public class ComplianceException extends BankingException {
    public ComplianceException(String message) { super(message, "COMPLIANCE_VIOLATION"); }
}
