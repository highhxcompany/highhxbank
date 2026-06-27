package com.enterprise.banking.exception;
public class MfaRequiredException extends BankingException {
    public MfaRequiredException(String message) { super(message, "MFA_REQUIRED"); }
}
