package com.corebank.product;

import com.corebank.common.RecordStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ProductVersionRepository extends JpaRepository<ProductVersion, Long> {
    List<ProductVersion> findByProductIdOrderByVersionNoAsc(String productId);
    Optional<ProductVersion> findFirstByProductIdAndRecordStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateDescVersionNoDesc(
            String productId, RecordStatus status, LocalDate date);
    Optional<ProductVersion> findFirstByProductIdOrderByVersionNoDesc(String productId);
    Optional<ProductVersion> findByProductIdAndVersionNo(String productId, int versionNo);
}
