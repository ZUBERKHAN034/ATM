package com.atm.dto;

import com.atm.entities.Customer;

import java.util.List;

/**
 * Returned by deposit(). Contains the updated customer plus any
 * debt settlements that were applied before adding to the balance.
 */
public record DepositResult(Customer customer, List<DebtSettlement> settlements) {

    /**
     * A single debt that was partially or fully settled during this deposit.
     */
    public record DebtSettlement(String creditorName, long settledCents) {}

    public boolean hadSettlements() {
        return settlements != null && !settlements.isEmpty();
    }
}
