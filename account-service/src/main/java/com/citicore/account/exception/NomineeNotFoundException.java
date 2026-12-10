package com.citicore.account.exception;

public class NomineeNotFoundException extends RuntimeException {

    public NomineeNotFoundException(String message) {
        super(message);
    }
}