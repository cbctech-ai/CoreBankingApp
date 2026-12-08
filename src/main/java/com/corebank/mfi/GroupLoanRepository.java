package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupLoanRepository extends JpaRepository<GroupLoan, String> {
    java.util.List<GroupLoan> findByGroupIdOrderByIdAsc(String groupId);
    java.util.List<GroupLoan> findAllByOrderByIdDesc();
}
