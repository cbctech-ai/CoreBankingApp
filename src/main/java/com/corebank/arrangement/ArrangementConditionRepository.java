package com.corebank.arrangement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArrangementConditionRepository extends JpaRepository<ArrangementCondition, Long> {
    List<ArrangementCondition> findByArrangementIdOrderByPropertyIdAscEffectiveDateAscIdAsc(String arrangementId);
}
