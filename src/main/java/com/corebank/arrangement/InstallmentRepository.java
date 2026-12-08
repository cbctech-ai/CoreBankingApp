package com.corebank.arrangement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface InstallmentRepository extends JpaRepository<Installment, Long> {
    List<Installment> findByArrangementIdOrderByNumberAsc(String arrangementId);
    List<Installment> findByArrangementIdAndStatusInOrderByNumberAsc(String arrangementId, Collection<Installment.Status> statuses);
    List<Installment> findByStatusInAndDueDateLessThanEqualOrderByArrangementIdAscNumberAsc(Collection<Installment.Status> statuses, LocalDate date);
}
