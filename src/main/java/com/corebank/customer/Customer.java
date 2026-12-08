package com.corebank.customer;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

import java.time.LocalDate;

@Entity
public class Customer extends AuditedRecord {

    public enum CustomerType { INDIVIDUAL, CORPORATE }
    public enum KycStatus { PENDING, VERIFIED, REJECTED }

    @Id
    private String id;

    @Column(unique = true, nullable = false, length = 20)
    private String mnemonic;

    @Column(nullable = false)
    private String shortName;

    private String fullName;

    @Enumerated(EnumType.STRING)
    private CustomerType type;

    private LocalDate dateOfBirth;
    private String nationality;
    private String residence;
    private String sector;
    private String industry;
    private String email;
    private String phone;
    private String address;
    private String idDocumentType;
    private String idDocumentNumber;

    @Enumerated(EnumType.STRING)
    private KycStatus kycStatus = KycStatus.PENDING;

    /** LOW, MEDIUM, HIGH. */
    private String riskRating = "LOW";

    protected Customer() {}

    public Customer(String id) { this.id = id; }

    public String getId() { return id; }
    public String getMnemonic() { return mnemonic; }
    public void setMnemonic(String mnemonic) { this.mnemonic = mnemonic; }
    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public CustomerType getType() { return type; }
    public void setType(CustomerType type) { this.type = type; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public String getNationality() { return nationality; }
    public void setNationality(String nationality) { this.nationality = nationality; }
    public String getResidence() { return residence; }
    public void setResidence(String residence) { this.residence = residence; }
    public String getSector() { return sector; }
    public void setSector(String sector) { this.sector = sector; }
    public String getIndustry() { return industry; }
    public void setIndustry(String industry) { this.industry = industry; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getIdDocumentType() { return idDocumentType; }
    public void setIdDocumentType(String idDocumentType) { this.idDocumentType = idDocumentType; }
    public String getIdDocumentNumber() { return idDocumentNumber; }
    public void setIdDocumentNumber(String idDocumentNumber) { this.idDocumentNumber = idDocumentNumber; }
    public KycStatus getKycStatus() { return kycStatus; }
    public void setKycStatus(KycStatus kycStatus) { this.kycStatus = kycStatus; }
    public String getRiskRating() { return riskRating; }
    public void setRiskRating(String riskRating) { this.riskRating = riskRating; }
}
