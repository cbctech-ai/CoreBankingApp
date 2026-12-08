package com.corebank.txn;

import com.corebank.common.RecordStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, String> {
    List<BankTransaction> findByRecordStatusOrderByReferenceAsc(RecordStatus status);
    List<BankTransaction> findAllByOrderByReferenceDesc();
}
