package com.corebank.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GlMappingRepository extends JpaRepository<GlMapping, Long> {
    Optional<GlMapping> findBySourceTypeAndSourceKey(GlMapping.SourceType type, String key);
}
