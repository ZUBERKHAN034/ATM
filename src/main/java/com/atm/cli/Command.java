package com.atm.cli;

/**
 * Commands the user can type. Each variant is a record so it carries
 * its own data (name, amount, target) without needing a separate DTO class.
 */
public interface Command {

    record Login(String name) implements Command {}
    record Deposit(long amountCents) implements Command {}
    record Withdraw(long amountCents) implements Command {}
    record Transfer(String target, long amountCents) implements Command {}
    record Logout() implements Command {}
}
