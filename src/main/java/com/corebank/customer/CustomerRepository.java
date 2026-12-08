package com.corebank.customer;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, String> {
    boolean existsByMnemonicIgnoreCase(String mnemonic);
}
