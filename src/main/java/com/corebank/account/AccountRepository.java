package com.corebank.account;

import com.corebank.common.RecordStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, String> {
    List<Account> findByCustomerId(String customerId);
    List<Account> findByCategoryAndRecordStatus(AccountCategory category, RecordStatus status);
    List<Account> findByCategory(AccountCategory category);
    Optional<Account> findByInternalCodeAndCurrency(String internalCode, String currency);
}
