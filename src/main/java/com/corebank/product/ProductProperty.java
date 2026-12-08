package com.corebank.product;

import jakarta.persistence.*;

/** A named property built from a property class, for example PRINCIPALINT (INTEREST) or ARRFEE (CHARGE). */
@Entity
public class ProductProperty {
    @Id
    @Column(length = 30)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PropertyClass propertyClass;

    private String description;

    protected ProductProperty() {}

    public ProductProperty(String id, PropertyClass propertyClass, String description) {
        this.id = id;
        this.propertyClass = propertyClass;
        this.description = description;
    }

    public String getId() { return id; }
    public PropertyClass getPropertyClass() { return propertyClass; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
