package com.corebank.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {
    List<LedgerEntry> findByAccountNumberOrderByIdAsc(String accountNumber);
    List<LedgerEntry> findByAccountNumberAndBookingDateBetweenOrderByIdAsc(String accountNumber, LocalDate from, LocalDate to);
    List<LedgerEntry> findByTransactionRefOrderByIdAsc(String transactionRef);
    List<LedgerEntry> findByEventRefOrderByIdAsc(String eventRef);
    List<LedgerEntry> findByBookingDateOrderByIdAsc(LocalDate bookingDate);
    List<LedgerEntry> findByPlCategoryOrderByIdAsc(String plCategory);
}
