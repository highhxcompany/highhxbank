package com.enterprise.banking.exception;
public class BusinessException extends BankingException {
    public BusinessException(String message) { super(message, "BUSINESS_ERROR"); }
}
