package com.corebank.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface AccountingEventRepository extends JpaRepository<AccountingEvent, String> {
    List<AccountingEvent> findBySourceRefOrderByReferenceAsc(String sourceRef);
    List<AccountingEvent> findByBookingDateOrderByReferenceAsc(LocalDate date);
    List<AccountingEvent> findByStatusOrderByValueDateAscReferenceAsc(AccountingEvent.Status status);
    List<AccountingEvent> findByStatusAndValueDateLessThanEqualOrderByReferenceAsc(AccountingEvent.Status status, LocalDate date);
}
