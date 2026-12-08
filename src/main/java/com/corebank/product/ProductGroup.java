package com.corebank.product;

import com.corebank.account.AccountCategory;
import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

/** Groups products of one line and fixes which properties they are built from. */
@Entity
public class ProductGroup {
    @Id
    @Column(length = 30)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductLine line;

    private String description;

    /** Ledger category of the accounts opened for this group's arrangements. */
    @Enumerated(EnumType.STRING)
    private AccountCategory accountCategory;

    /** Property ids that products of this group may use. */
    @Convert(converter = ListConverter.class)
    @Column(length = 1000)
    private List<String> properties = new ArrayList<>();

    /** Of those, the properties every product must define. */
    @Convert(converter = ListConverter.class)
    @Column(length = 1000)
    private List<String> mandatoryProperties = new ArrayList<>();

    protected ProductGroup() {}

    public ProductGroup(String id, ProductLine line, String description, AccountCategory accountCategory) {
        this.id = id;
        this.line = line;
        this.description = description;
        this.accountCategory = accountCategory;
    }

    public String getId() { return id; }
    public ProductLine getLine() { return line; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public AccountCategory getAccountCategory() { return accountCategory; }
    public List<String> getProperties() { return properties; }
    public void setProperties(List<String> properties) { this.properties = new ArrayList<>(properties); }
    public List<String> getMandatoryProperties() { return mandatoryProperties; }
    public void setMandatoryProperties(List<String> m) { this.mandatoryProperties = new ArrayList<>(m); }
}
