package com.atm.dto;

/**
 * Returned by transfer(). Three possible outcomes:
 * <ul>
 *   <li>{@link FullTransfer} — sender had enough balance, money moved cleanly</li>
 *   <li>{@link PartialWithDebt} — sender didn't have enough, only partial money moved,
 *       shortfall recorded as debt</li>
 *   <li>{@link NoTransferDebtOnly} — target already owed the sender money,
 *       debt was reduced instead of moving new money</li>
 * </ul>
 */
public interface TransferOutcome {

    record FullTransfer(long amountCents, long remainingBalanceCents) implements TransferOutcome {}
    record PartialWithDebt(long transferredCents, long debtCreatedCents, long remainingBalanceCents) implements TransferOutcome {}
    record NoTransferDebtOnly(long debtReducedByCents, long remainingDebtCents) implements TransferOutcome {}
}
