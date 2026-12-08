package com.corebank.mfi;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A centre meeting's collection sheet as filled in by the field officer: attendance and cash collected per loan.
 * Nothing is posted until a second user (usually the branch manager) authorises it.
 */
@Entity
@Table(indexes = @Index(columnList = "centreId"))
public class CentreMeeting extends AuditedRecord {

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false, length = 20) private String centreId;
    @Column(nullable = false) private LocalDate meetingDate;
    @Column(precision = 19, scale = 2) private BigDecimal totalDue = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal totalCollected = BigDecimal.ZERO;
    private int membersPresent;
    private int membersExpected;
    private String notes;
    private LocalDate postedOn;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "centre_meeting_entry", joinColumns = @JoinColumn(name = "meeting_id"))
    @OrderColumn(name = "line_no")
    private List<MeetingEntry> entries = new ArrayList<>();

    protected CentreMeeting() {}

    public CentreMeeting(String id, String centreId, LocalDate meetingDate) {
        this.id = id;
        this.centreId = centreId;
        this.meetingDate = meetingDate;
    }

    public String getId() { return id; }
    public String getCentreId() { return centreId; }
    public LocalDate getMeetingDate() { return meetingDate; }
    public BigDecimal getTotalDue() { return totalDue; }
    public void setTotalDue(BigDecimal totalDue) { this.totalDue = totalDue; }
    public BigDecimal getTotalCollected() { return totalCollected; }
    public void setTotalCollected(BigDecimal totalCollected) { this.totalCollected = totalCollected; }
    public int getMembersPresent() { return membersPresent; }
    public void setMembersPresent(int membersPresent) { this.membersPresent = membersPresent; }
    public int getMembersExpected() { return membersExpected; }
    public void setMembersExpected(int membersExpected) { this.membersExpected = membersExpected; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LocalDate getPostedOn() { return postedOn; }
    public void setPostedOn(LocalDate postedOn) { this.postedOn = postedOn; }
    public List<MeetingEntry> getEntries() { return entries; }
}
