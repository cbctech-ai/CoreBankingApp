package com.corebank.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccountingRuleRepository extends JpaRepository<AccountingRule, Long> {
    List<AccountingRule> findByEventTypeOrderByLegNoAsc(String eventType);
    List<AccountingRule> findAllByOrderByEventTypeAscLegNoAsc();
    void deleteByEventType(String eventType);
}
