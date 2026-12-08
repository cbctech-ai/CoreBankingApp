package com.corebank.product;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A dated set of conditions for a product. New arrangements use the latest authorised version whose
 * effective date is on or before their start date; existing arrangements keep the conditions they started with.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"productId", "versionNo"}))
public class ProductVersion extends AuditedRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String productId;

    private int versionNo;

    @Column(nullable = false)
    private LocalDate effectiveDate;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "versionId")
    @OrderBy("propertyId")
    private List<ProductCondition> conditions = new ArrayList<>();

    protected ProductVersion() {}

    public ProductVersion(String productId, int versionNo, LocalDate effectiveDate) {
        this.productId = productId;
        this.versionNo = versionNo;
        this.effectiveDate = effectiveDate;
    }

    public Long getId() { return id; }
    public String getProductId() { return productId; }
    public int getVersionNo() { return versionNo; }
    public LocalDate getEffectiveDate() { return effectiveDate; }
    public List<ProductCondition> getConditions() { return conditions; }

    public ProductCondition condition(String propertyId) {
        return conditions.stream().filter(c -> c.getPropertyId().equals(propertyId)).findFirst().orElse(null);
    }
}
