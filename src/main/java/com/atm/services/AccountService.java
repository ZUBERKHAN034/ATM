package com.atm.services;

import com.atm.dto.DepositResult;
import com.atm.dto.TransferOutcome;
import com.atm.entities.Customer;

public interface AccountService {

    Customer withdraw(String name, long amountCents);

    DepositResult deposit(String name, long amountCents);

    TransferOutcome transfer(String senderName, String targetName, long amountCents);
}
