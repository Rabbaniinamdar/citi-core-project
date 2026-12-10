package com.citicore.account.exception;

public class AccountTierNotFoundException extends RuntimeException {

    public AccountTierNotFoundException(String message) {
        super(message);
    }
}