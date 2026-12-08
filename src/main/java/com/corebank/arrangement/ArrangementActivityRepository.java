package com.corebank.arrangement;

import com.corebank.common.RecordStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArrangementActivityRepository extends JpaRepository<ArrangementActivity, String> {
    List<ArrangementActivity> findByArrangementIdOrderByReferenceAsc(String arrangementId);
    List<ArrangementActivity> findByRecordStatusOrderByReferenceAsc(RecordStatus status);
    boolean existsByArrangementIdAndRecordStatus(String arrangementId, RecordStatus status);
}
