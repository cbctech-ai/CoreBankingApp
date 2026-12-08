package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BorrowerGroupRepository extends JpaRepository<BorrowerGroup, String> {
    java.util.List<BorrowerGroup> findByCentreId(String centreId);
}
