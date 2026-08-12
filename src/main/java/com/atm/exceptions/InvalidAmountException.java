package com.atm.exceptions;

public class InvalidAmountException extends AtmException {

    public InvalidAmountException() {
        super("Amount must be positive");
    }
}
