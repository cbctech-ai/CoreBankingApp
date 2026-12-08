package com.corebank.mfi;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * A joint-liability group (JLG) or self-help group (SHG) attached to a centre. It is UNAUTHORISED while it is
 * being formed and becomes LIVE when a second user recognises it (the group recognition test).
 */
@Entity
public class BorrowerGroup extends AuditedRecord {

    public enum GroupType { JLG, SHG }

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 20)
    private String centreId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private GroupType type;

    private LocalDate formedOn;

    protected BorrowerGroup() {}

    public BorrowerGroup(String id, String name, String centreId, GroupType type, LocalDate formedOn) {
        this.id = id;
        this.name = name;
        this.centreId = centreId;
        this.type = type;
        this.formedOn = formedOn;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getCentreId() { return centreId; }
    public GroupType getType() { return type; }
    public LocalDate getFormedOn() { return formedOn; }
}
