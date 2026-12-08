package com.corebank.product;

import jakarta.persistence.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** Values of one property inside a product version, plus which of them may be negotiated per arrangement. */
@Entity
public class ProductCondition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String propertyId;

    @Enumerated(EnumType.STRING)
    private PropertyClass propertyClass;

    @Convert(converter = MapConverter.class)
    @Column(length = 2000)
    private Map<String, String> attributes = new LinkedHashMap<>();

    /**
     * Negotiable attributes. Value is "min..max" (either side may be empty for no bound)
     * or "*" for any value.
     */
    @Convert(converter = MapConverter.class)
    @Column(length = 2000)
    private Map<String, String> negotiable = new LinkedHashMap<>();

    protected ProductCondition() {}

    public ProductCondition(String propertyId, PropertyClass propertyClass, Map<String, String> attributes,
                            Map<String, String> negotiable) {
        this.propertyId = propertyId;
        this.propertyClass = propertyClass;
        this.attributes = new LinkedHashMap<>(attributes);
        this.negotiable = negotiable == null ? new LinkedHashMap<>() : new LinkedHashMap<>(negotiable);
    }

    public Long getId() { return id; }
    public String getPropertyId() { return propertyId; }
    public PropertyClass getPropertyClass() { return propertyClass; }
    public Map<String, String> getAttributes() { return attributes; }
    public Map<String, String> getNegotiable() { return negotiable; }
}
