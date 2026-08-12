package com.atm.services;

import com.atm.entities.Customer;

public interface CustomerService {

    Customer login(String name);

    Customer findByName(String name);
}
