package com.citicore.account.exception;

public class AccountHoldException extends RuntimeException {

    public AccountHoldException(String message) {
        super(message);
    }

    public AccountHoldException(String message, Throwable cause) {
        super(message, cause);
    }
}