package com.corebank.mfi;

import jakarta.persistence.*;

/** A node of the MFI's office hierarchy: region, then area, then branch. Centres hang off branches. */
@Entity
public class OrgUnit {

    public enum Level { REGION, AREA, BRANCH }

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Level level;

    @Column(length = 20)
    private String parentId;

    protected OrgUnit() {}

    public OrgUnit(String id, String name, Level level, String parentId) {
        this.id = id;
        this.name = name;
        this.level = level;
        this.parentId = parentId;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Level getLevel() { return level; }
    public String getParentId() { return parentId; }
}
