package com.corebank.product;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

@Entity
public class Product {
    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false, length = 30)
    private String groupId;

    @Enumerated(EnumType.STRING)
    private ProductLine line;

    private String description;

    @Convert(converter = ListConverter.class)
    private List<String> currencies = new ArrayList<>();

    protected Product() {}

    public Product(String id, String groupId, ProductLine line, String description, List<String> currencies) {
        this.id = id;
        this.groupId = groupId;
        this.line = line;
        this.description = description;
        this.currencies = new ArrayList<>(currencies);
    }

    public String getId() { return id; }
    public String getGroupId() { return groupId; }
    public ProductLine getLine() { return line; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public List<String> getCurrencies() { return currencies; }
    public void setCurrencies(List<String> currencies) { this.currencies = new ArrayList<>(currencies); }
}
