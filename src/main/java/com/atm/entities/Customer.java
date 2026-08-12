package com.atm.entities;

import lombok.Builder;
import lombok.NonNull;

import java.util.List;

/**
 * A bank customer. Immutable — every operation creates a new instance
 * via {@link #builder()} rather than mutating in place.
 *
 * <p>All money is stored in cents as a {@code long} to avoid floating-point
 * rounding. Display conversion happens at the output boundary only.
 */
@Builder
public record Customer(@NonNull String name,
                       long balanceCents,
                       List<Debt> debts) {

    public Customer {
        if (balanceCents < 0) {
            throw new IllegalArgumentException("Balance cannot be negative");
        }
        // store an unmodifiable copy so nobody can mutate debts behind our back
        debts = debts != null ? List.copyOf(debts) : List.of();
    }

    /** New customer with zero balance and no debts. */
    public Customer(String name) {
        this(name, 0L, List.of());
    }
}
