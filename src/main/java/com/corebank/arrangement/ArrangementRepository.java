package com.corebank.arrangement;

import com.corebank.product.ProductLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ArrangementRepository extends JpaRepository<Arrangement, String> {
    List<Arrangement> findByCustomerId(String customerId);
    List<Arrangement> findByLineAndStateIn(ProductLine line, Collection<ArrangementState> states);
    List<Arrangement> findByLineAndStateInAndMaturityDateLessThanEqual(ProductLine line, Collection<ArrangementState> states, LocalDate date);
    Optional<Arrangement> findByAccountNumber(String accountNumber);
    List<Arrangement> findAllByOrderByArrangementIdDesc();
}
