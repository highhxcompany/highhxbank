package com.enterprise.banking.exception;
public class ResourceNotFoundException extends BankingException {
    public ResourceNotFoundException(String message) { super(message, "NOT_FOUND"); }
}
