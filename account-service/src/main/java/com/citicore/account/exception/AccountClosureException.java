package com.citicore.account.exception;

public class AccountClosureException extends RuntimeException {

    public AccountClosureException(String message) {
        super(message);
    }

    public AccountClosureException(String message, Throwable cause) {
        super(message, cause);
    }
}