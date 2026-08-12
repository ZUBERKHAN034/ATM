package com.atm.entities;

import lombok.NonNull;

/**
 * A debt owed by one customer to another. Both the creditor and debtor
 * hold a reference to the same debt so it can be displayed from either
 * side during login (owed-to vs owed-from).
 */
public record Debt(@NonNull String creditorName,
                   @NonNull String debtorName,
                   long amountCents) {

    public Debt {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("Debt amount must be positive");
        }
    }
}
