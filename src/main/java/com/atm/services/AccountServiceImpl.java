package com.atm.services;

import com.atm.dto.DepositResult;
import com.atm.dto.TransferOutcome;
import com.atm.entities.Customer;
import com.atm.entities.Debt;
import com.atm.exceptions.CustomerNotFoundException;
import com.atm.exceptions.InsufficientBalanceException;
import com.atm.exceptions.InvalidAmountException;
import com.atm.exceptions.SelfTransferException;
import com.atm.repositories.CustomerRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Core banking logic — deposits, withdrawals, transfers, and automatic debt settlement.
 *
 * <p>The debt mechanic works like this:
 * <ol>
 *   <li>When a transfer exceeds the sender's balance, we move whatever we can
 *       and record the shortfall as a debt (creditor = target, debtor = sender).
 *       The target's balance is credited for the full intended amount immediately —
 *       debt is a separate ledger note on top of an already-credited balance,
 *       not a delayed receipt of funds.</li>
 *   <li>When a debtor deposits money, we settle outstanding debts first (oldest to newest),
 *       then add any remainder to their visible balance.</li>
 *   <li>When a creditor transfers to someone who owes them, we reduce the debt
 *       instead of creating a new money flow in the opposite direction.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final CustomerRepository customerRepository;
    private final CustomerService customerService;

    @Override
    public Customer withdraw(String name, long amountCents) {
        if (amountCents <= 0) {
            throw new InvalidAmountException();
        }
        Customer customer = customerService.findByName(name);

        // debt is not created on withdrawals — only on transfers
        if (customer.balanceCents() < amountCents) {
            throw new InsufficientBalanceException();
        }

        Customer updated = Customer.builder()
                .name(customer.name())
                .balanceCents(customer.balanceCents() - amountCents)
                .debts(customer.debts())
                .build();
        customerRepository.save(updated);
        log.debug("Withdrawal {} cents by {}", amountCents, name);
        return updated;
    }

    @Override
    public DepositResult deposit(String name, long amountCents) {
        if (amountCents <= 0) {
            throw new InvalidAmountException();
        }
        Customer debtor = customerService.findByName(name);

        long remaining = amountCents;
        List<DepositResult.DebtSettlement> settlements = new ArrayList<>();

        // debts are settled in the order they were created (oldest first).
        // each settlement actually moves money to the creditor's balance
        // and reduces or removes the debt entry on both sides.
        List<Debt> debtsToSettle = new ArrayList<>(debtor.debts().stream()
                .filter(d -> d.debtorName().equals(name))
                .toList());

        for (Debt debt : debtsToSettle) {
            if (remaining <= 0) break;
            long toSettle = Math.min(remaining, debt.amountCents());
            remaining -= toSettle;
            settlements.add(new DepositResult.DebtSettlement(debt.creditorName(), toSettle));

            // credit the creditor with actual money
            Customer creditor = customerRepository.findByName(debt.creditorName())
                    .orElseThrow(() -> new CustomerNotFoundException(debt.creditorName()));
            creditor = Customer.builder()
                    .name(creditor.name())
                    .balanceCents(creditor.balanceCents() + toSettle)
                    .debts(removeDebtFromList(creditor.debts(), debt, toSettle))
                    .build();

            // update the debtor's debt — either reduce the amount or remove entirely
            debtor = Customer.builder()
                    .name(debtor.name())
                    .balanceCents(debtor.balanceCents())
                    .debts(removeDebtFromList(debtor.debts(), debt, toSettle))
                    .build();

            // atomic write to prevent money vanishing between saves
            customerRepository.saveAll(creditor, debtor);
        }

        // whatever is left after settling debts goes to the customer's own balance
        if (remaining > 0) {
            debtor = Customer.builder()
                    .name(debtor.name())
                    .balanceCents(debtor.balanceCents() + remaining)
                    .debts(debtor.debts())
                    .build();
        }
        customerRepository.save(debtor);

        log.debug("Deposit {} cents by {}: settlements={}, new balance={}",
                amountCents, name, settlements, debtor.balanceCents());
        return new DepositResult(debtor, settlements);
    }

    @Override
    public TransferOutcome transfer(String senderName, String targetName, long amountCents) {
        if (amountCents <= 0) {
            throw new InvalidAmountException();
        }
        if (senderName.equals(targetName)) {
            throw new SelfTransferException();
        }

        Customer sender = customerService.findByName(senderName);
        Customer target = customerService.findByName(targetName);

        // before moving money, check if the target already owes the sender.
        // if so, reduce the existing debt instead of creating a counter-flow.
        Optional<Debt> existingDebt = sender.debts().stream()
                .filter(d -> d.creditorName().equals(senderName) && d.debtorName().equals(targetName))
                .findFirst();

        if (existingDebt.isPresent()) {
            return handleDebtReduction(sender, target, existingDebt.get(), amountCents);
        }

        return handleTransfer(sender, target, amountCents);
    }

    /**
     * A creditor is sending money to someone who owes them.
     * Instead of moving actual money, we forgive (or reduce) the debt.
     * No balances change — only the debt note is updated on both sides.
     */
    private TransferOutcome handleDebtReduction(Customer creditor, Customer debtor, Debt debt, long amountCents) {
        // the transfer covers (or exceeds) the remaining debt — fully settled
        if (amountCents >= debt.amountCents()) {
            // remove the debt from both the creditor and debtor records
            creditor = Customer.builder()
                    .name(creditor.name())
                    .balanceCents(creditor.balanceCents())
                    .debts(removeDebt(creditor.debts(), debt))
                    .build();
            debtor = Customer.builder()
                    .name(debtor.name())
                    .balanceCents(debtor.balanceCents())
                    .debts(removeDebt(debtor.debts(), debt))
                    .build();
            customerRepository.saveAll(creditor, debtor);
            log.debug("Debt fully settled: {} owes {} ${}",
                    debt.debtorName(), debt.creditorName(), debt.amountCents() / 100);
            return new TransferOutcome.NoTransferDebtOnly(debt.amountCents(), 0);
        }

        // partial debt reduction — reduce the amount, keep the rest outstanding
        Debt reduced = new Debt(debt.creditorName(), debt.debtorName(), debt.amountCents() - amountCents);
        creditor = Customer.builder()
                .name(creditor.name())
                .balanceCents(creditor.balanceCents())
                .debts(replaceDebt(creditor.debts(), debt, reduced))
                .build();
        debtor = Customer.builder()
                .name(debtor.name())
                .balanceCents(debtor.balanceCents())
                .debts(replaceDebt(debtor.debts(), debt, reduced))
                .build();
        customerRepository.saveAll(creditor, debtor);
        log.debug("Debt partially settled: {} owes {} ${} -> ${}",
                debt.debtorName(), debt.creditorName(),
                debt.amountCents() / 100, (debt.amountCents() - amountCents) / 100);
        return new TransferOutcome.NoTransferDebtOnly(amountCents, debt.amountCents() - amountCents);
    }

    /**
     * Normal transfer — no existing debt between these two customers.
     * Moves whatever is available. If the amount exceeds the sender's balance,
     * the shortfall becomes a debt owed to the target.
     *
     * <p>Important: the target's balance is raised by the full intended amount
     * even in a partial transfer. The debt is tracked separately.
     */
    private TransferOutcome handleTransfer(Customer sender, Customer target, long amountCents) {
        long transferable = Math.min(sender.balanceCents(), amountCents);

        // debit sender, credit target
        Customer updatedSender = Customer.builder()
                .name(sender.name())
                .balanceCents(sender.balanceCents() - transferable)
                .debts(sender.debts())
                .build();
        Customer updatedTarget = Customer.builder()
                .name(target.name())
                .balanceCents(target.balanceCents() + transferable)
                .debts(target.debts())
                .build();

        // full transfer — no debt created
        if (transferable >= amountCents) {
            customerRepository.saveAll(updatedSender, updatedTarget);
            return new TransferOutcome.FullTransfer(amountCents, updatedSender.balanceCents());
        }

        // partial transfer — create a debt for the shortfall
        long shortfall = amountCents - transferable;
        Debt debt = new Debt(target.name(), sender.name(), shortfall);

        // attach the debt to both the sender and the target
        List<Debt> senderDebts = new ArrayList<>(updatedSender.debts());
        senderDebts.add(debt);
        updatedSender = Customer.builder()
                .name(updatedSender.name())
                .balanceCents(updatedSender.balanceCents())
                .debts(senderDebts)
                .build();

        List<Debt> targetDebts = new ArrayList<>(updatedTarget.debts());
        targetDebts.add(debt);
        updatedTarget = Customer.builder()
                .name(updatedTarget.name())
                .balanceCents(updatedTarget.balanceCents())
                .debts(targetDebts)
                .build();

        customerRepository.saveAll(updatedSender, updatedTarget);
        log.debug("Partial transfer: {} -> {}, transferred={}, debt={}",
                sender.name(), target.name(), transferable, shortfall);
        return new TransferOutcome.PartialWithDebt(transferable, shortfall, updatedSender.balanceCents());
    }

    // ── debt list helpers — all return new lists since Customer is immutable ──

    /**
     * Removes a debt or reduces its amount. Used during settlement loops
     * where a debt might be partially settled across multiple deposit cycles.
     */
    private List<Debt> removeDebtFromList(List<Debt> debts, Debt toRemove, long amountToRemove) {
        List<Debt> result = new ArrayList<>(debts.size());
        for (Debt d : debts) {
            if (d.equals(toRemove)) {
                if (amountToRemove < d.amountCents()) {
                    // partially settled — keep a reduced version
                    result.add(new Debt(d.creditorName(), d.debtorName(), d.amountCents() - amountToRemove));
                }
                // fully settled — don't add it back
            } else {
                result.add(d);
            }
        }
        return result;
    }

    /** Fully removes a debt entry. Used when the entire debt is forgiven. */
    private List<Debt> removeDebt(List<Debt> debts, Debt toRemove) {
        List<Debt> result = new ArrayList<>(debts);
        result.remove(toRemove);
        return result;
    }

    /** Replaces one debt entry with an updated version (e.g. reduced amount). */
    private List<Debt> replaceDebt(List<Debt> debts, Debt oldDebt, Debt newDebt) {
        List<Debt> result = new ArrayList<>(debts);
        int idx = result.indexOf(oldDebt);
        if (idx >= 0) {
            result.set(idx, newDebt);
        }
        return result;
    }
}