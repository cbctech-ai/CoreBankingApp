package com.corebank.customer;

import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class CustomerService {

    private final CustomerRepository repo;
    private final IdGenerator ids;

    public CustomerService(CustomerRepository repo, IdGenerator ids) {
        this.repo = repo;
        this.ids = ids;
    }

    public Customer create(CustomerRequest r, String user) {
        if (repo.existsByMnemonicIgnoreCase(r.mnemonic())) {
            throw BusinessException.badRequest("Mnemonic " + r.mnemonic() + " is already used");
        }
        if (r.type() == Customer.CustomerType.INDIVIDUAL && r.dateOfBirth() == null) {
            throw BusinessException.badRequest("Date of birth is mandatory for individual customers");
        }
        Customer c = new Customer(ids.customerId());
        c.setMnemonic(r.mnemonic().toUpperCase());
        apply(c, r);
        c.markInput(user);
        return repo.save(c);
    }

    public Customer amend(String id, CustomerRequest r, String user) {
        Customer c = get(id);
        if (c.getRecordStatus() == RecordStatus.CLOSED) {
            throw BusinessException.badRequest("Customer " + id + " is closed");
        }
        apply(c, r);
        c.markInput(user); // amendments go back through authorisation
        return c;
    }

    /** Authorising a customer completes KYC. */
    public Customer authorise(String id, String user) {
        Customer c = get(id);
        c.markAuthorised(user);
        c.setKycStatus(Customer.KycStatus.VERIFIED);
        return c;
    }

    public Customer reject(String id, String user) {
        Customer c = get(id);
        c.markRejected(user);
        c.setKycStatus(Customer.KycStatus.REJECTED);
        return c;
    }

    @Transactional(readOnly = true)
    public Customer get(String id) {
        return repo.findById(id).orElseThrow(() -> BusinessException.notFound("Customer", id));
    }

    /** Throws unless the customer is authorised and KYC verified. */
    @Transactional(readOnly = true)
    public Customer requireActive(String id) {
        Customer c = get(id);
        if (c.getRecordStatus() != RecordStatus.LIVE || c.getKycStatus() != Customer.KycStatus.VERIFIED) {
            throw BusinessException.badRequest("Customer " + id + " is not authorised / KYC verified");
        }
        return c;
    }

    @Transactional(readOnly = true)
    public List<Customer> list() {
        return repo.findAll();
    }

    private void apply(Customer c, CustomerRequest r) {
        c.setShortName(r.shortName());
        c.setFullName(r.fullName() == null ? r.shortName() : r.fullName());
        c.setType(r.type());
        c.setDateOfBirth(r.dateOfBirth());
        c.setNationality(r.nationality());
        c.setResidence(r.residence());
        c.setSector(r.sector());
        c.setIndustry(r.industry());
        c.setEmail(r.email());
        c.setPhone(r.phone());
        c.setAddress(r.address());
        c.setIdDocumentType(r.idDocumentType());
        c.setIdDocumentNumber(r.idDocumentNumber());
        if (r.riskRating() != null) c.setRiskRating(r.riskRating().toUpperCase());
    }
}
