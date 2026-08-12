package com.atm.services;

import com.atm.entities.Customer;
import com.atm.exceptions.AtmException;
import com.atm.exceptions.CustomerNotFoundException;
import com.atm.repositories.CustomerRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerServiceImpl implements CustomerService {

    private final CustomerRepository customerRepository;

    @Override
    public Customer login(String name) {
        if (name == null || name.isBlank()) {
            throw new AtmException("Name cannot be empty");
        }
        Customer customer = customerRepository.findByName(name)
                .orElseGet(() -> {
                    Customer newCustomer = new Customer(name);
                    return customerRepository.save(newCustomer);
                });
        log.debug("Customer logged in: {}", name);
        return customer;
    }

    @Override
    public Customer findByName(String name) {
        return customerRepository.findByName(name)
                .orElseThrow(() -> new CustomerNotFoundException(name));
    }
}
