package com.atm.cli;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Converts raw stdin lines into typed Command objects.
 * Dollar amounts are immediately converted to cents for internal use.
 */
@Component
public class CommandParser {

    public Command parse(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }

        String trimmed = line.trim();
        String[] parts = trimmed.split("\\s+");
        String command = parts[0].toLowerCase();

        if (command.equals("login")) {
            if (parts.length < 2) return null;
            String name = trimmed.substring("login".length()).trim();
            return new Command.Login(name);
        }

        if (command.equals("deposit")) {
            if (parts.length < 2) return null;
            long amount = parseCents(parts[1]);
            return new Command.Deposit(amount);
        }

        if (command.equals("withdraw")) {
            if (parts.length < 2) return null;
            long amount = parseCents(parts[1]);
            return new Command.Withdraw(amount);
        }

        if (command.equals("transfer")) {
            if (parts.length < 3) return null;
            long amount = parseCents(parts[parts.length - 1]);
            String rest = trimmed.substring("transfer".length(), trimmed.lastIndexOf(parts[parts.length - 1])).trim();
            return new Command.Transfer(rest, amount);
        }

        if (command.equals("logout")) {
            return new Command.Logout();
        }

        return null;
    }

    /**
     * Converts a dollar string (e.g. "100") to cents (10000).
     * Uses BigDecimal to avoid floating-point surprises on fractional inputs.
     */
    private long parseCents(String amountStr) {
        try {
            return new BigDecimal(amountStr).multiply(BigDecimal.valueOf(100)).longValueExact();
        } catch (ArithmeticException e) {
            return new BigDecimal(amountStr).multiply(BigDecimal.valueOf(100)).longValue();
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
