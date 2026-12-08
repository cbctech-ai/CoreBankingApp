package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrgUnitRepository extends JpaRepository<OrgUnit, String> {
    java.util.List<OrgUnit> findByParentId(String parentId);
}
