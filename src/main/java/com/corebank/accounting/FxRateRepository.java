package com.corebank.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FxRateRepository extends JpaRepository<FxRate, Long> {
    Optional<FxRate> findFirstByCurrencyAndEffectiveDateLessThanEqualOrderByEffectiveDateDescIdDesc(String currency, LocalDate date);
    List<FxRate> findByCurrencyOrderByEffectiveDateDescIdDesc(String currency);
    List<FxRate> findAllByOrderByCurrencyAscEffectiveDateDescIdDesc();
}
