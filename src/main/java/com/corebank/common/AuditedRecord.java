package com.corebank.common;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

/** Audit and maker-checker fields shared by every business record. */
@MappedSuperclass
public abstract class AuditedRecord {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecordStatus recordStatus = RecordStatus.UNAUTHORISED;

    @Column(nullable = false, length = 50)
    private String inputter;

    private LocalDateTime inputTime;

    @Column(length = 50)
    private String authoriser;

    private LocalDateTime authoriseTime;

    @Version
    private long version;

    /** Called when an inputter creates the record. */
    public void markInput(String user) {
        this.inputter = user;
        this.inputTime = LocalDateTime.now();
        this.recordStatus = RecordStatus.UNAUTHORISED;
    }

    /** Four-eyes check: the authoriser must be a different user from the inputter. */
    public void markAuthorised(String user) {
        if (recordStatus != RecordStatus.UNAUTHORISED) {
            throw BusinessException.badRequest("Record is not awaiting authorisation (status " + recordStatus + ")");
        }
        if (user.equalsIgnoreCase(inputter)) {
            throw BusinessException.badRequest("Authoriser must be different from inputter " + inputter);
        }
        this.authoriser = user;
        this.authoriseTime = LocalDateTime.now();
        this.recordStatus = RecordStatus.LIVE;
    }

    public void markRejected(String user) {
        if (recordStatus != RecordStatus.UNAUTHORISED) {
            throw BusinessException.badRequest("Only unauthorised records can be rejected");
        }
        this.authoriser = user;
        this.authoriseTime = LocalDateTime.now();
        this.recordStatus = RecordStatus.REVERSED;
    }

    public RecordStatus getRecordStatus() { return recordStatus; }
    public void setRecordStatus(RecordStatus recordStatus) { this.recordStatus = recordStatus; }
    public String getInputter() { return inputter; }
    public LocalDateTime getInputTime() { return inputTime; }
    public String getAuthoriser() { return authoriser; }
    public LocalDateTime getAuthoriseTime() { return authoriseTime; }
    public long getVersion() { return version; }
}
