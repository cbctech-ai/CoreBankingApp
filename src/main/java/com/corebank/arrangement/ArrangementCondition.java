package com.corebank.arrangement;

import com.corebank.product.MapConverter;
import com.corebank.product.PropertyClass;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** The arrangement's own copy of a property's values, dated, so changes keep their history. */
@Entity
@Table(indexes = @Index(columnList = "arrangementId"))
public class ArrangementCondition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String arrangementId;

    @Column(nullable = false, length = 30)
    private String propertyId;

    @Enumerated(EnumType.STRING)
    private PropertyClass propertyClass;

    private LocalDate effectiveDate;

    /** Activity that created this version of the condition. */
    private String activityRef;

    @Convert(converter = MapConverter.class)
    @Column(length = 2000)
    private Map<String, String> attributes = new LinkedHashMap<>();

    protected ArrangementCondition() {}

    public ArrangementCondition(String arrangementId, String propertyId, PropertyClass propertyClass,
                                LocalDate effectiveDate, String activityRef, Map<String, String> attributes) {
        this.arrangementId = arrangementId;
        this.propertyId = propertyId;
        this.propertyClass = propertyClass;
        this.effectiveDate = effectiveDate;
        this.activityRef = activityRef;
        this.attributes = new LinkedHashMap<>(attributes);
    }

    public Long getId() { return id; }
    public String getArrangementId() { return arrangementId; }
    public String getPropertyId() { return propertyId; }
    public PropertyClass getPropertyClass() { return propertyClass; }
    public LocalDate getEffectiveDate() { return effectiveDate; }
    public String getActivityRef() { return activityRef; }
    public Map<String, String> getAttributes() { return attributes; }
}
