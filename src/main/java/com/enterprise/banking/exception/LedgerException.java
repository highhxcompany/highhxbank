package com.enterprise.banking.exception;
public class LedgerException extends BankingException {
    public LedgerException(String message) { super(message, "LEDGER_ERROR"); }
}
