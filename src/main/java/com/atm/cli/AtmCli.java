package com.atm.cli;

import com.atm.dto.DepositResult;
import com.atm.dto.TransferOutcome;
import com.atm.entities.Customer;
import com.atm.exceptions.AtmException;
import com.atm.services.AccountService;
import com.atm.services.CustomerService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Reads commands from stdin, delegates to the service layer, and prints results.
 *
 * <p>This is the only class that knows about user I/O. All business rules live
 * in {@link com.atm.services.AccountServiceImpl}. Error handling is centralized
 * here — every {@link com.atm.exceptions.AtmException} is caught and printed
 * as a user-friendly message, never a stack trace.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AtmCli implements CommandLineRunner {

    private final CustomerService customerService;
    private final AccountService accountService;
    private final CommandParser parser;
    private final OutputFormatter formatter;

    private String currentUser;
    private boolean interactive;

    @Override
    public void run(String... args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        // only show the $ prompt when a real person is typing (not piped input)
        interactive = System.console() != null;
        String line;

        prompt();

        while ((line = reader.readLine()) != null) {
            Command command = parser.parse(line);
            if (command == null) {
                prompt();
                continue;
            }

            try {
                String output = execute(command);
                if (output != null && !output.isEmpty()) {
                    System.out.println(output);
                }
                prompt();
            } catch (AtmException e) {
                System.out.println(e.getMessage());
                prompt();
            }
        }
    }

    private void prompt() {
        if (interactive) {
            System.out.print("$ ");
            System.out.flush();
        }
    }

    private String execute(Command command) {
        if (command instanceof Command.Login) {
            return handleLogin((Command.Login) command);
        }
        if (command instanceof Command.Deposit) {
            return handleDeposit((Command.Deposit) command);
        }
        if (command instanceof Command.Withdraw) {
            return handleWithdraw((Command.Withdraw) command);
        }
        if (command instanceof Command.Transfer) {
            return handleTransfer((Command.Transfer) command);
        }
        if (command instanceof Command.Logout) {
            return handleLogout();
        }
        return null;
    }

    private String handleLogin(Command.Login cmd) {
        Customer customer = customerService.login(cmd.name());
        currentUser = cmd.name();
        log.debug("User logged in: {}", currentUser);
        return formatter.formatLogin(customer);
    }

    private String handleDeposit(Command.Deposit cmd) {
        ensureLoggedIn();
        DepositResult result = accountService.deposit(currentUser, cmd.amountCents());
        return formatter.formatDepositResult(result);
    }

    private String handleWithdraw(Command.Withdraw cmd) {
        ensureLoggedIn();
        Customer customer = accountService.withdraw(currentUser, cmd.amountCents());
        return formatter.formatBalanceAndDebts(customer);
    }

    private String handleTransfer(Command.Transfer cmd) {
        ensureLoggedIn();
        TransferOutcome outcome = accountService.transfer(currentUser, cmd.target(), cmd.amountCents());
        // re-fetch sender so we have the latest balance and debt state
        Customer sender = customerService.login(currentUser);
        return formatter.formatTransfer(outcome, sender, cmd.target());
    }

    private String handleLogout() {
        if (currentUser == null) {
            return null;
        }
        String name = currentUser;
        currentUser = null;
        log.debug("User logged out: {}", name);
        return formatter.formatLogout(name);
    }

    private void ensureLoggedIn() {
        if (currentUser == null) {
            throw new AtmException("No user logged in");
        }
    }
}
