package com.atm.repositories;

import com.atm.entities.Customer;

import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class CustomerRepository {

    private final Map<String, Customer> store = new ConcurrentHashMap<>();

    public Optional<Customer> findByName(String name) {
        return Optional.ofNullable(store.get(name));
    }

    public Customer save(Customer customer) {
        store.put(customer.name(), customer);
        return customer;
    }

    public void saveAll(Customer... customers) {
        // synchronized to prevent partial writes if two threads interleave
        synchronized (store) {
            for (Customer customer : customers) {
                store.put(customer.name(), customer);
            }
        }
    }
}
