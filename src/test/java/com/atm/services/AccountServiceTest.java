package com.atm.services;

import com.atm.dto.DepositResult;
import com.atm.dto.TransferOutcome;
import com.atm.entities.Customer;
import com.atm.entities.Debt;
import com.atm.exceptions.*;
import com.atm.repositories.CustomerRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AccountServiceTest {

    private CustomerRepository repository;
    private CustomerServiceImpl customerService;
    private AccountServiceImpl accountService;

    @BeforeEach
    void setUp() {
        repository = new CustomerRepository();
        customerService = new CustomerServiceImpl(repository);
        accountService = new AccountServiceImpl(repository, customerService);
    }

    // ── Login & Customer Service ──────────────────────────

    @Test
    void loginNewCustomerCreatesAccountWithZeroBalance() {
        Customer alice = customerService.login("Alice");
        assertEquals("Alice", alice.name());
        assertEquals(0L, alice.balanceCents());
        assertTrue(alice.debts().isEmpty());
    }

    @Test
    void loginExistingCustomerPreservesState() {
        customerService.login("Alice");
        accountService.deposit("Alice", 100_00);

        Customer alice = customerService.login("Alice");
        assertEquals(100_00L, alice.balanceCents());
    }

    @Test
    void customerNotFoundThrowsException() {
        assertThrows(CustomerNotFoundException.class, () -> customerService.findByName("Nobody"));
    }

    // ── Deposit ───────────────────────────────────────────

    @Test
    void depositIncreasesBalance() {
        customerService.login("Alice");
        DepositResult result = accountService.deposit("Alice", 100_00);
        assertEquals(100_00L, result.customer().balanceCents());
        assertFalse(result.hadSettlements());
    }

    @Test
    void depositWithNegativeAmountThrowsException() {
        customerService.login("Alice");
        assertThrows(InvalidAmountException.class, () -> accountService.deposit("Alice", -50));
        assertThrows(InvalidAmountException.class, () -> accountService.deposit("Alice", 0));
    }

    @Test
    void depositForUnknownCustomerThrowsException() {
        assertThrows(CustomerNotFoundException.class, () -> accountService.deposit("Nobody", 100));
    }

    // ── Withdraw ──────────────────────────────────────────

    @Test
    void withdrawDecreasesBalance() {
        customerService.login("Alice");
        accountService.deposit("Alice", 100_00);
        Customer result = accountService.withdraw("Alice", 30_00);
        assertEquals(70_00L, result.balanceCents());
    }

    @Test
    void withdrawInsufficientBalanceThrowsException() {
        customerService.login("Alice");
        accountService.deposit("Alice", 50_00);
        assertThrows(InsufficientBalanceException.class, () -> accountService.withdraw("Alice", 100_00));
    }

    @Test
    void withdrawNegativeAmountThrowsException() {
        customerService.login("Alice");
        assertThrows(InvalidAmountException.class, () -> accountService.withdraw("Alice", 0));
        assertThrows(InvalidAmountException.class, () -> accountService.withdraw("Alice", -10));
    }

    // ── Transfer: full ─────────────────────────────────────

    @Test
    void fullTransferMovesMoney() {
        customerService.login("Alice");
        accountService.deposit("Alice", 100_00);
        customerService.login("Bob");

        TransferOutcome outcome = accountService.transfer("Alice", "Bob", 50_00);

        assertInstanceOf(TransferOutcome.FullTransfer.class, outcome);
        TransferOutcome.FullTransfer ft = (TransferOutcome.FullTransfer) outcome;
        assertEquals(50_00L, ft.amountCents());
        assertEquals(50_00L, ft.remainingBalanceCents());

        Customer alice = customerService.login("Alice");
        assertEquals(50_00L, alice.balanceCents());

        Customer bob = customerService.login("Bob");
        assertEquals(50_00L, bob.balanceCents());
    }

    // ── Transfer: partial + debt ───────────────────────────

    @Test
    void partialTransferCreatesDebt() {
        customerService.login("Alice");
        customerService.login("Bob");

        accountService.deposit("Alice", 30_00);

        TransferOutcome outcome = accountService.transfer("Alice", "Bob", 100_00);

        assertInstanceOf(TransferOutcome.PartialWithDebt.class, outcome);
        TransferOutcome.PartialWithDebt p = (TransferOutcome.PartialWithDebt) outcome;
        assertEquals(30_00L, p.transferredCents());
        assertEquals(70_00L, p.debtCreatedCents());
        assertEquals(0L, p.remainingBalanceCents());

        Customer alice = customerService.login("Alice");
        assertEquals(0L, alice.balanceCents());
        List<Debt> aliceDebts = alice.debts();
        assertEquals(1, aliceDebts.size());
        assertEquals("Bob", aliceDebts.getFirst().creditorName());
        assertEquals("Alice", aliceDebts.getFirst().debtorName());
        assertEquals(70_00L, aliceDebts.getFirst().amountCents());

        Customer bob = customerService.login("Bob");
        assertEquals(30_00L, bob.balanceCents());
    }

    // ── Full transcript scenario ───────────────────────────

    @Test
    void fullTranscriptScenario() {
        customerService.login("Alice");
        accountService.deposit("Alice", 100_00);

        customerService.login("Bob");
        accountService.deposit("Bob", 80_00);

        TransferOutcome t1 = accountService.transfer("Bob", "Alice", 50_00);
        assertInstanceOf(TransferOutcome.FullTransfer.class, t1);
        assertEquals(30_00L, customerService.login("Bob").balanceCents());

        TransferOutcome t2 = accountService.transfer("Bob", "Alice", 100_00);
        assertInstanceOf(TransferOutcome.PartialWithDebt.class, t2);
        TransferOutcome.PartialWithDebt partial = (TransferOutcome.PartialWithDebt) t2;
        assertEquals(30_00L, partial.transferredCents());
        assertEquals(70_00L, partial.debtCreatedCents());

        Customer bobAfter = customerService.login("Bob");
        assertEquals(0L, bobAfter.balanceCents());
        List<Debt> bobDebts = bobAfter.debts().stream()
                .filter(d -> d.debtorName().equals("Bob"))
                .toList();
        assertEquals(1, bobDebts.size());
        assertEquals(70_00L, bobDebts.getFirst().amountCents());

        DepositResult d1 = accountService.deposit("Bob", 30_00);
        assertTrue(d1.hadSettlements());
        assertEquals(30_00L, d1.settlements().getFirst().settledCents());

        bobAfter = customerService.login("Bob");
        assertEquals(0L, bobAfter.balanceCents());
        bobDebts = bobAfter.debts().stream().filter(d -> d.debtorName().equals("Bob")).toList();
        assertEquals(1, bobDebts.size());
        assertEquals(40_00L, bobDebts.getFirst().amountCents());

        Customer alice = customerService.login("Alice");
        assertEquals(210_00L, alice.balanceCents());

        TransferOutcome t3 = accountService.transfer("Alice", "Bob", 30_00);
        assertInstanceOf(TransferOutcome.NoTransferDebtOnly.class, t3);
        TransferOutcome.NoTransferDebtOnly dr = (TransferOutcome.NoTransferDebtOnly) t3;
        assertEquals(30_00L, dr.debtReducedByCents());
        assertEquals(10_00L, dr.remainingDebtCents());

        alice = customerService.login("Alice");
        assertEquals(210_00L, alice.balanceCents());

        DepositResult d2 = accountService.deposit("Bob", 100_00);
        assertTrue(d2.hadSettlements());
        assertEquals(10_00L, d2.settlements().getFirst().settledCents());

        bobAfter = customerService.login("Bob");
        assertEquals(90_00L, bobAfter.balanceCents());
        assertTrue(bobAfter.debts().stream().noneMatch(d -> d.debtorName().equals("Bob")));
    }

    // ── Debt auto-settlement on deposit ────────────────────

    @Test
    void depositSettlesDebtBeforeAddingToBalance() {
        customerService.login("Alice");
        customerService.login("Bob");
        accountService.deposit("Alice", 100_00);
        accountService.transfer("Alice", "Bob", 170_00);

        DepositResult result = accountService.deposit("Alice", 100_00);

        assertTrue(result.hadSettlements());
        DepositResult.DebtSettlement s = result.settlements().getFirst();
        assertEquals("Bob", s.creditorName());
        assertEquals(70_00L, s.settledCents());
        assertEquals(30_00L, result.customer().balanceCents());
    }

    @Test
    void depositPartiallySettlesDebt() {
        customerService.login("Alice");
        customerService.login("Bob");
        accountService.deposit("Alice", 100_00);
        accountService.transfer("Alice", "Bob", 170_00);

        DepositResult result = accountService.deposit("Alice", 30_00);

        assertTrue(result.hadSettlements());
        assertEquals("Bob", result.settlements().getFirst().creditorName());
        assertEquals(30_00L, result.settlements().getFirst().settledCents());
        assertEquals(0L, result.customer().balanceCents());
    }

    // ── Creditor transfers to debtor reduces debt ───────────

    @Test
    void creditorTransferToDebtorReducesDebtFully() {
        customerService.login("Alice");
        customerService.login("Bob");
        accountService.deposit("Alice", 50_00);
        accountService.deposit("Bob", 30_00);
        accountService.transfer("Bob", "Alice", 100_00);

        TransferOutcome outcome = accountService.transfer("Alice", "Bob", 70_00);

        assertInstanceOf(TransferOutcome.NoTransferDebtOnly.class, outcome);
        TransferOutcome.NoTransferDebtOnly d = (TransferOutcome.NoTransferDebtOnly) outcome;
        assertEquals(70_00L, d.debtReducedByCents());
        assertEquals(0L, d.remainingDebtCents());
    }

    @Test
    void creditorTransferToDebtorReducesDebtPartially() {
        customerService.login("Alice");
        customerService.login("Bob");
        accountService.deposit("Alice", 50_00);
        accountService.deposit("Bob", 30_00);
        accountService.transfer("Bob", "Alice", 100_00);

        TransferOutcome outcome = accountService.transfer("Alice", "Bob", 30_00);

        assertInstanceOf(TransferOutcome.NoTransferDebtOnly.class, outcome);
        TransferOutcome.NoTransferDebtOnly d = (TransferOutcome.NoTransferDebtOnly) outcome;
        assertEquals(30_00L, d.debtReducedByCents());
        assertEquals(40_00L, d.remainingDebtCents());
    }

    // ── Edge cases ─────────────────────────────────────────

    @Test
    void transferToSelfThrowsException() {
        customerService.login("Alice");
        assertThrows(SelfTransferException.class, () -> accountService.transfer("Alice", "Alice", 50_00));
    }

    @Test
    void transferToUnknownTargetThrowsException() {
        customerService.login("Alice");
        assertThrows(CustomerNotFoundException.class, () -> accountService.transfer("Alice", "Nobody", 50_00));
    }

    @Test
    void transferNegativeAmountThrowsException() {
        customerService.login("Alice");
        customerService.login("Bob");
        assertThrows(InvalidAmountException.class, () -> accountService.transfer("Alice", "Bob", 0));
        assertThrows(InvalidAmountException.class, () -> accountService.transfer("Alice", "Bob", -10));
    }

    // ── Multiple debts settlement ──────────────────────────

    @Test
    void settlesMultipleDebtsInOrder() {
        customerService.login("Alice");
        customerService.login("Bob");
        customerService.login("Charlie");

        accountService.deposit("Bob", 50_00);
        accountService.deposit("Charlie", 60_00);

        accountService.transfer("Alice", "Bob", 50_00);
        accountService.transfer("Alice", "Charlie", 40_00);

        DepositResult result = accountService.deposit("Alice", 70_00);

        assertTrue(result.hadSettlements());
        assertEquals(2, result.settlements().size());
        assertEquals("Bob", result.settlements().get(0).creditorName());
        assertEquals(50_00L, result.settlements().get(0).settledCents());
        assertEquals("Charlie", result.settlements().get(1).creditorName());
        assertEquals(20_00L, result.settlements().get(1).settledCents());
    }
}
