package com.enterprise.banking.exception;
public class SystemException extends BankingException {
    public SystemException(String message) { super(message, "SYSTEM_ERROR"); }
}
