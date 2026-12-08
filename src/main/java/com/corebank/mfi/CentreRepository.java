package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CentreRepository extends JpaRepository<Centre, String> {
    java.util.List<Centre> findByBranchId(String branchId);
}
