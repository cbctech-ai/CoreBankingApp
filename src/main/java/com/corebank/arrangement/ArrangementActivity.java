package com.corebank.arrangement;

import com.corebank.common.AuditedRecord;
import com.corebank.product.MapConverter;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** One event in an arrangement's life. User activities wait for authorisation before they run. */
@Entity
@Table(indexes = @Index(columnList = "arrangementId"))
public class ArrangementActivity extends AuditedRecord {

    @Id
    @Column(length = 30)
    private String reference;

    @Column(nullable = false, length = 30)
    private String arrangementId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivityType activityType;

    private LocalDate effectiveDate;

    /** Activity inputs, e.g. amount for REPAY, or propertyId plus attr.* values for CHANGE_CONDITION. */
    @Convert(converter = MapConverter.class)
    @Column(length = 2000)
    private Map<String, String> inputs = new LinkedHashMap<>();

    /** What the activity did, e.g. amounts posted and ledger references. */
    @Column(length = 1000)
    private String result;

    protected ArrangementActivity() {}

    public ArrangementActivity(String reference, String arrangementId, ActivityType activityType, LocalDate effectiveDate,
                               Map<String, String> inputs) {
        this.reference = reference;
        this.arrangementId = arrangementId;
        this.activityType = activityType;
        this.effectiveDate = effectiveDate;
        this.inputs = inputs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(inputs);
    }

    public String getReference() { return reference; }
    public String getArrangementId() { return arrangementId; }
    public ActivityType getActivityType() { return activityType; }
    public LocalDate getEffectiveDate() { return effectiveDate; }
    public Map<String, String> getInputs() { return inputs; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
}
