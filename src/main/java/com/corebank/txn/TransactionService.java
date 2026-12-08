package com.corebank.txn;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.accounting.AccountingService;
import com.corebank.accounting.EventRequest;
import com.corebank.accounting.Events;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@Transactional
public class TransactionService {

    private final BankTransactionRepository repo;
    private final AccountService accounts;
    private final AccountingService accounting;
    private final IdGenerator ids;
    private final BankDateService dates;

    public TransactionService(BankTransactionRepository repo, AccountService accounts, AccountingService accounting,
                              IdGenerator ids, BankDateService dates) {
        this.repo = repo;
        this.accounts = accounts;
        this.accounting = accounting;
        this.ids = ids;
        this.dates = dates;
    }

    /** Input step: validates and stores the instruction as UNAUTHORISED. Nothing is posted yet. */
    public BankTransaction input(TransactionRequest r, String user) {
        Account debit, credit;
        switch (r.type()) {
            case CASH_DEPOSIT -> {
                credit = customerAccount(r.creditAccount(), "creditAccount");
                debit = accounts.internal(InternalAccounts.CASH, credit.getCurrency());
            }
            case CASH_WITHDRAWAL -> {
                debit = customerAccount(r.debitAccount(), "debitAccount");
                credit = accounts.internal(InternalAccounts.CASH, debit.getCurrency());
            }
            case TRANSFER -> {
                debit = customerAccount(r.debitAccount(), "debitAccount");
                credit = customerAccount(r.creditAccount(), "creditAccount");
                if (debit.getAccountNumber().equals(credit.getAccountNumber())) {
                    throw BusinessException.badRequest("Debit and credit accounts must differ");
                }
                if (!debit.getCurrency().equals(credit.getCurrency())) {
                    throw BusinessException.badRequest("Cross-currency transfers are not supported in phase 1");
                }
            }
            default -> throw BusinessException.badRequest("Unsupported type " + r.type());
        }
        BigDecimal charge = r.charge() == null ? BigDecimal.ZERO : r.charge();
        if (r.type() != TransactionType.CASH_DEPOSIT) {
            BigDecimal needed = r.amount().add(charge);
            if (debit.available().compareTo(needed) < 0) {
                throw BusinessException.badRequest("Insufficient funds in " + debit.getAccountNumber()
                        + " (available " + debit.available() + ", needed " + needed + ")");
            }
        }
        String prefix = r.type() == TransactionType.TRANSFER ? "FT" : "TT";
        BankTransaction t = new BankTransaction(ids.reference(prefix), r.type(), debit.getAccountNumber(),
                credit.getAccountNumber(), r.amount(), debit.getCurrency(), r.narrative(), dates.today());
        t.setCharge(charge);
        t.markInput(user);
        return repo.save(t);
    }

    /** Authorise step: second user approves, and the transaction's accounting event is posted. */
    public BankTransaction authorise(String ref, String user) {
        BankTransaction t = get(ref);
        t.markAuthorised(user);
        EventRequest.Builder e = switch (t.getType()) {
            case CASH_DEPOSIT -> EventRequest.of(Events.CASH_DEPOSIT, t.getCurrency()).role("CUSTOMER", t.getCreditAccount());
            case CASH_WITHDRAWAL -> EventRequest.of(Events.CASH_WITHDRAWAL, t.getCurrency()).role("CUSTOMER", t.getDebitAccount());
            case TRANSFER -> EventRequest.of(Events.TRANSFER, t.getCurrency())
                    .role("DEBIT", t.getDebitAccount()).role("CREDIT", t.getCreditAccount());
        };
        accounting.raise(e.source(t.getReference()).narrative(narrative(t))
                .amount("PRINCIPAL", t.getAmount()).amount("CHARGE", t.getCharge()).build());
        return t;
    }

    public BankTransaction reject(String ref, String user) {
        BankTransaction t = get(ref);
        t.markRejected(user);
        return t;
    }

    /** Reverses an authorised transaction by posting the opposite entries. */
    public BankTransaction reverse(String ref, String user) {
        BankTransaction t = get(ref);
        if (t.getRecordStatus() != RecordStatus.LIVE) {
            throw BusinessException.badRequest("Only authorised transactions can be reversed");
        }
        String revRef = accounting.reverseSource(t.getReference(), "transaction reversed by " + user).get(0).getReference();
        t.setRecordStatus(RecordStatus.REVERSED);
        t.setReversalRef(revRef);
        return t;
    }

    @Transactional(readOnly = true)
    public BankTransaction get(String ref) {
        return repo.findById(ref).orElseThrow(() -> BusinessException.notFound("Transaction", ref));
    }

    @Transactional(readOnly = true)
    public List<BankTransaction> list(RecordStatus status) {
        return status == null ? repo.findAllByOrderByReferenceDesc() : repo.findByRecordStatusOrderByReferenceAsc(status);
    }

    private Account customerAccount(String number, String field) {
        if (number == null || number.isBlank()) throw BusinessException.badRequest(field + " is required");
        Account a = accounts.get(number);
        if (a.getCategory() != AccountCategory.CURRENT && a.getCategory() != AccountCategory.SAVINGS) {
            throw BusinessException.badRequest(number + " is not a current or savings account");
        }
        if (a.getRecordStatus() != RecordStatus.LIVE) {
            throw BusinessException.badRequest("Account " + number + " is not live");
        }
        return a;
    }

    private String narrative(BankTransaction t) {
        if (t.getNarrative() != null && !t.getNarrative().isBlank()) return t.getNarrative();
        return switch (t.getType()) {
            case CASH_DEPOSIT -> "Cash deposit";
            case CASH_WITHDRAWAL -> "Cash withdrawal";
            case TRANSFER -> "Transfer " + t.getDebitAccount() + " to " + t.getCreditAccount();
        };
    }
}
