package com.corebank.mfi;

import com.corebank.arrangement.ScheduleCalculator.Frequency;
import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * A centre: the village or locality where a field officer meets the borrower groups on a fixed day.
 * Loans of its groups fall due on its meeting dates.
 */
@Entity
public class Centre extends AuditedRecord {

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 20)
    private String branchId;

    private String village;

    @Column(length = 50)
    private String fieldOfficer;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private DayOfWeek meetingDay;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Frequency meetingFrequency;

    /** The first meeting; later meetings follow at the meeting frequency. */
    private LocalDate firstMeetingDate;

    protected Centre() {}

    public Centre(String id, String name, String branchId, Frequency meetingFrequency, LocalDate firstMeetingDate) {
        this.id = id;
        this.name = name;
        this.branchId = branchId;
        this.meetingFrequency = meetingFrequency;
        this.firstMeetingDate = firstMeetingDate;
        this.meetingDay = firstMeetingDate.getDayOfWeek();
    }

    /** The first meeting on or after {@code d}. */
    public LocalDate meetingOnOrAfter(LocalDate d) {
        if (!d.isAfter(firstMeetingDate)) return firstMeetingDate;
        int k = switch (meetingFrequency) {
            case WEEKLY -> (int) ((d.toEpochDay() - firstMeetingDate.toEpochDay()) / 7);
            case FORTNIGHTLY -> (int) ((d.toEpochDay() - firstMeetingDate.toEpochDay()) / 14);
            case MONTHLY -> (int) java.time.temporal.ChronoUnit.MONTHS.between(firstMeetingDate, d);
        };
        int j = Math.max(0, k - 1);
        LocalDate m = meetingFrequency.nth(firstMeetingDate, j);
        while (m.isBefore(d)) m = meetingFrequency.nth(firstMeetingDate, ++j);
        return m;
    }

    public boolean isMeetingDate(LocalDate d) { return meetingOnOrAfter(d).equals(d); }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getBranchId() { return branchId; }
    public String getVillage() { return village; }
    public void setVillage(String village) { this.village = village; }
    public String getFieldOfficer() { return fieldOfficer; }
    public void setFieldOfficer(String fieldOfficer) { this.fieldOfficer = fieldOfficer; }
    public DayOfWeek getMeetingDay() { return meetingDay; }
    public Frequency getMeetingFrequency() { return meetingFrequency; }
    public LocalDate getFirstMeetingDate() { return firstMeetingDate; }
}
