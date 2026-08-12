package com.atm.exceptions;

public class CustomerNotFoundException extends AtmException {

    public CustomerNotFoundException(String name) {
        super("Customer not found: " + name);
    }
}
