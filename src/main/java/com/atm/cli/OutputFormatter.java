package com.atm.cli;

import com.atm.dto.DepositResult;
import com.atm.dto.TransferOutcome;
import com.atm.entities.Customer;
import com.atm.entities.Debt;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Formats service-layer results into the text output the user sees.
 * This is the only place that knows about display formatting —
 * the service layer deals in cents, this layer converts to dollars.
 */
@Component
public class OutputFormatter {

    public String formatLogin(Customer customer) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hello, ").append(customer.name()).append("!\n");
        appendBalanceAndDebts(sb, customer);
        return sb.toString().trim();
    }

    /** Balance + debts only, no greeting. Used for withdraw output. */
    public String formatBalanceAndDebts(Customer customer) {
        StringBuilder sb = new StringBuilder();
        appendBalanceAndDebts(sb, customer);
        return sb.toString().trim();
    }

    public String formatLogout(String name) {
        return "Goodbye, " + name + "!";
    }

    public String formatDepositResult(DepositResult result) {
        StringBuilder sb = new StringBuilder();
        Customer customer = result.customer();
        List<DepositResult.DebtSettlement> settlements = result.settlements();

        // if any debts were auto-settled during this deposit, show each one
        if (settlements != null && !settlements.isEmpty()) {
            for (DepositResult.DebtSettlement s : settlements) {
                sb.append("Transferred $").append(centsToDollars(s.settledCents()))
                        .append(" to ").append(s.creditorName()).append("\n");
            }
        }

        appendBalanceAndDebts(sb, customer);
        return sb.toString().trim();
    }

    public String formatTransfer(TransferOutcome outcome, Customer sender, String targetName) {
        StringBuilder sb = new StringBuilder();

        if (outcome instanceof TransferOutcome.FullTransfer) {
            TransferOutcome.FullTransfer f = (TransferOutcome.FullTransfer) outcome;
            appendTransferLine(sb, f.amountCents(), targetName);
            appendBalanceAndDebts(sb, sender);
        } else if (outcome instanceof TransferOutcome.PartialWithDebt) {
            TransferOutcome.PartialWithDebt p = (TransferOutcome.PartialWithDebt) outcome;
            // only show the transferred line if something actually moved
            appendTransferLine(sb, p.transferredCents(), targetName);
            appendBalanceAndDebts(sb, sender);
        } else if (outcome instanceof TransferOutcome.NoTransferDebtOnly) {
            // debt reduction — no money moved, just show balance + updated debts
            appendBalanceAndDebts(sb, sender);
        }

        return sb.toString().trim();
    }

    /** Shows up to 2 extra lines: how much the customer owes, and how much is owed to them. */
    private void appendBalanceAndDebts(StringBuilder sb, Customer customer) {
        sb.append("Your balance is $").append(centsToDollars(customer.balanceCents()));

        // debts where this customer is the debtor (they owe money to others)
        List<Debt> owedTo = customer.debts().stream()
                .filter(d -> d.debtorName().equals(customer.name()))
                .toList();
        for (Debt d : owedTo) {
            sb.append("\nOwed $").append(centsToDollars(d.amountCents()))
                    .append(" to ").append(d.creditorName());
        }

        // debts where this customer is the creditor (others owe them money)
        List<Debt> owedBy = customer.debts().stream()
                .filter(d -> d.creditorName().equals(customer.name()))
                .toList();
        for (Debt d : owedBy) {
            sb.append("\nOwed $").append(centsToDollars(d.amountCents()))
                    .append(" from ").append(d.debtorName());
        }
    }

    private void appendTransferLine(StringBuilder sb, long amountCents, String targetName) {
        if (amountCents > 0) {
            sb.append("Transferred $").append(centsToDollars(amountCents))
                    .append(" to ").append(targetName).append("\n");
        }
    }

    private String centsToDollars(long cents) {
        return String.valueOf(cents / 100);
    }
}
