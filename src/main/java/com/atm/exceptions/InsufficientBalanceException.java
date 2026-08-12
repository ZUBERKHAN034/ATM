package com.atm.exceptions;

public class InsufficientBalanceException extends AtmException {

    public InsufficientBalanceException() {
        super("Insufficient balance");
    }
}
