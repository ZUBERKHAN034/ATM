package com.atm.exceptions;

public class SelfTransferException extends AtmException {

    public SelfTransferException() {
        super("Cannot transfer to yourself");
    }
}
