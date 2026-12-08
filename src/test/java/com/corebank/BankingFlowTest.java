package com.corebank;

import com.corebank.account.*;
import com.corebank.arrangement.*;
import com.corebank.cob.CloseOfBusinessService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.RecordStatus;
import com.corebank.customer.Customer;
import com.corebank.customer.CustomerRequest;
import com.corebank.customer.CustomerService;
import com.corebank.product.*;
import com.corebank.txn.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:flowtest;DB_CLOSE_DELAY=-1")
class BankingFlowTest {

    @Autowired CustomerService customers;
    @Autowired AccountService accounts;
    @Autowired TransactionService txns;
    @Autowired ArrangementService arrangements;
    @Autowired ProductCatalogService catalog;
    @Autowired CloseOfBusinessService cob;
    @Autowired BankDateService dates;
    @Autowired AccountRepository accountRepo;

    private static final String MAKER = "ALICE";
    private static final String CHECKER = "BOB";

    private Customer newCustomer(String mnemonic) {
        Customer c = customers.create(new CustomerRequest(mnemonic, mnemonic + " Short", null, Customer.CustomerType.INDIVIDUAL,
                LocalDate.of(1990, 5, 1), "IN", "IN", "1001", "PRIVATE", null, null, null, "PASSPORT", "P123", null), MAKER);
        return customers.authorise(c.getId(), CHECKER);
    }

    private Arrangement book(ArrangementRequest r) {
        ArrangementActivity act = arrangements.create(r, MAKER);
        arrangements.authorise(act.getReference(), CHECKER);
        return arrangements.get(act.getArrangementId());
    }

    private String openAccount(String customerId, String product) {
        return book(new ArrangementRequest(product, customerId, null, null, null, null, null)).getAccountNumber();
    }

    private ArrangementActivity activity(String arrId, ActivityRequest r) {
        ArrangementActivity a = arrangements.input(arrId, r, MAKER);
        return arrangements.authorise(a.getReference(), CHECKER);
    }

    private void deposit(String account, String amount) {
        BankTransaction t = txns.input(new TransactionRequest(TransactionType.CASH_DEPOSIT, null, account, new BigDecimal(amount), null, null), MAKER);
        txns.authorise(t.getReference(), CHECKER);
    }

    private BigDecimal bal(String acc) { return accounts.get(acc).getBalance(); }

    @Autowired com.corebank.accounting.AccountingReportService reports;

    @SuppressWarnings("unchecked")
    private void assertLedgerBalanced() {
        Map<String, Object> tb = reports.trialBalance();
        assertEquals(Boolean.TRUE, tb.get("balanced"), "trial balance (accounts + P&L) must be zero: " + tb.get("totalsByCurrency"));
        Map<String, Object> bs = reports.balanceSheet("USD");
        assertEquals(Boolean.TRUE, bs.get("balanced"), "assets must equal liabilities + equity: " + bs);
        assertTrue(((List<?>) bs.get("unmapped")).isEmpty(), "every balance must map to a GL line");
    }

    private Map<String, Map<String, String>> loanInsurance() {
        return Map.of("LOANINSURANCE", Map.of("provider", "SAFELIFE", "lifeCover", "Y", "lifeCoverAmount", "12000",
                "disabilityCover", "Y", "disabilityCoverAmount", "6000", "premiumAmount", "120"));
    }

    @Test
    void starterCatalogueIsLoaded() {
        assertEquals(5, catalog.listProducts().size()); // four starter products plus JLG.LOAN
        ProductVersion v = catalog.effective("PERSONAL.LOAN", dates.today());
        assertEquals(RecordStatus.LIVE, v.getRecordStatus());
        assertEquals("12", v.condition("PRINCIPALINT").getAttributes().get("rate"));
    }

    @Test
    void makerCheckerIsEnforced() {
        Customer c = customers.create(new CustomerRequest("SAMEUSER", "Same", null, Customer.CustomerType.CORPORATE,
                null, null, null, null, null, null, null, null, null, null, null), MAKER);
        assertThrows(BusinessException.class, () -> customers.authorise(c.getId(), MAKER));
        assertThrows(BusinessException.class, () -> arrangements.create(
                new ArrangementRequest("CURRENT.ACCOUNT", c.getId(), null, null, null, null, null), MAKER));
        Customer ok = newCustomer("SAMEUSER2");
        ArrangementActivity act = arrangements.create(new ArrangementRequest("CURRENT.ACCOUNT", ok.getId(), null, null, null, null, null), MAKER);
        assertThrows(BusinessException.class, () -> arrangements.authorise(act.getReference(), MAKER));
        assertEquals(ArrangementState.PENDING, arrangements.get(act.getArrangementId()).getState());
    }

    @Test
    void productVersionsAndNegotiation() {
        // Negotiated overdraft within range works; above range or non-negotiable attributes fail
        Customer c = newCustomer("NEGOTIATOR");
        Arrangement acc = book(new ArrangementRequest("CURRENT.ACCOUNT", c.getId(), null, null, null, null,
                Map.of("OVERDRAFT", Map.of("overdraftLimit", "1000"))));
        assertEquals(0, accounts.get(acc.getAccountNumber()).getOverdraftLimit().compareTo(new BigDecimal("1000")));
        assertThrows(BusinessException.class, () -> arrangements.create(new ArrangementRequest("CURRENT.ACCOUNT", c.getId(),
                null, null, null, null, Map.of("OVERDRAFT", Map.of("overdraftLimit", "9000"))), MAKER));
        assertThrows(BusinessException.class, () -> arrangements.create(new ArrangementRequest("CURRENT.ACCOUNT", c.getId(),
                null, null, null, null, Map.of("CRINTEREST", Map.of("rate", "2"))), MAKER));

        // New product version with a higher savings rate, effective today: new arrangements get it, old ones keep theirs
        Arrangement oldSav = book(new ArrangementRequest("SAVINGS.ACCOUNT", c.getId(), null, null, null, null, null));
        ProductVersion v2 = catalog.newVersion("SAVINGS.ACCOUNT", new ProductRequests.VersionRequest(dates.today(),
                List.of(new ProductRequests.ConditionRequest("CRINTEREST", Map.of("rate", "4", "dayBasis", "ACT365"), Map.of("rate", "0..5")))), MAKER);
        assertEquals(2, v2.getVersionNo());
        assertThrows(BusinessException.class, () -> catalog.authoriseVersion("SAVINGS.ACCOUNT", 2, MAKER));
        catalog.authoriseVersion("SAVINGS.ACCOUNT", 2, CHECKER);
        Arrangement newSav = book(new ArrangementRequest("SAVINGS.ACCOUNT", c.getId(), null, null, null, null, null));
        assertEquals(2, newSav.getProductVersionNo());
        assertEquals(0, accounts.get(newSav.getAccountNumber()).getInterestRate().compareTo(new BigDecimal("4")));
        assertEquals(0, accounts.get(oldSav.getAccountNumber()).getInterestRate().compareTo(new BigDecimal("3")));

        // Change condition activity on an existing account
        activity(oldSav.getArrangementId(), new ActivityRequest(ActivityType.CHANGE_CONDITION, "CRINTEREST", Map.of("rate", "4.5"), null));
        assertEquals(0, accounts.get(oldSav.getAccountNumber()).getInterestRate().compareTo(new BigDecimal("4.5")));
        assertEquals(2, arrangements.conditionHistory(oldSav.getArrangementId()).size());
    }

    @Test
    void tellerAndTransferFlow() {
        Customer a = newCustomer("TELLERA");
        Customer b = newCustomer("TELLERB");
        String accA = openAccount(a.getId(), "CURRENT.ACCOUNT");
        String accB = openAccount(b.getId(), "SAVINGS.ACCOUNT");

        deposit(accA, "1000.00");
        BankTransaction ft = txns.input(new TransactionRequest(TransactionType.TRANSFER, accA, accB,
                new BigDecimal("250.00"), new BigDecimal("5.00"), "Rent"), MAKER);
        assertEquals(new BigDecimal("1000.00"), bal(accA), "nothing posts before authorisation");
        txns.authorise(ft.getReference(), CHECKER);
        assertEquals(new BigDecimal("745.00"), bal(accA));
        assertEquals(new BigDecimal("250.00"), bal(accB));
        assertThrows(BusinessException.class, () -> txns.input(new TransactionRequest(TransactionType.CASH_WITHDRAWAL,
                accB, null, new BigDecimal("300.00"), null, null), MAKER));
        txns.reverse(ft.getReference(), CHECKER);
        assertEquals(new BigDecimal("1000.00"), bal(accA));
        assertLedgerBalanced();
    }

    @Test
    void loanLifecycleWithInsuranceFeesAndRateChange() {
        Customer c = newCustomer("BORROWER");
        String settle = openAccount(c.getId(), "CURRENT.ACCOUNT");

        // Outside product limits
        assertThrows(BusinessException.class, () -> arrangements.create(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null,
                settle, new BigDecimal("90000"), 12, loanInsurance()), MAKER));
        assertThrows(BusinessException.class, () -> arrangements.create(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null,
                settle, new BigDecimal("12000"), 12, Map.of("PRINCIPALINT", Map.of("rate", "20"))), MAKER));
        // Not insured without reason
        assertThrows(BusinessException.class, () -> arrangements.create(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null,
                settle, new BigDecimal("12000"), 12, Map.of("LOANINSURANCE", Map.of("insured", "N"))), MAKER));

        Arrangement loan = book(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null, settle, new BigDecimal("12000"), 12, loanInsurance()));
        assertEquals(ArrangementState.ACTIVE, loan.getState());
        assertEquals("LIFE_AND_DISABILITY", arrangements.currentConditions(loan.getArrangementId()).get("LOANINSURANCE").get("insuranceType"));
        assertEquals(new BigDecimal("-12000.00"), bal(loan.getAccountNumber()));
        // 12,000 - 1% arrangement fee (120) - premium 120
        assertEquals(new BigDecimal("11760.00"), bal(settle));
        assertEquals(new BigDecimal("120.00"), bal(InternalAccounts.number(InternalAccounts.INSURANCE_PAYABLE, "USD")));

        List<Installment> sched = arrangements.schedule(loan.getArrangementId());
        assertEquals(12, sched.size());
        assertEquals(new BigDecimal("1066.19"), sched.get(0).totalDue());

        LocalDate firstDue = sched.get(0).getDueDate();
        while (!dates.today().isAfter(firstDue)) cob.run();
        assertEquals(Installment.Status.PAID, arrangements.schedule(loan.getArrangementId()).get(0).getStatus());

        // Rate change re-schedules the remaining 11 instalments
        activity(loan.getArrangementId(), new ActivityRequest(ActivityType.CHANGE_CONDITION, "PRINCIPALINT", Map.of("rate", "9"), null));
        List<Installment> after = arrangements.schedule(loan.getArrangementId());
        assertEquals(12, after.size());
        assertEquals(new BigDecimal("82.90"), after.get(1).getInterestDue()); // 11,053.81 * 9% / 12
        BigDecimal principalLeft = after.stream().skip(1).map(Installment::getPrincipalDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("11053.81"), principalLeft);

        // Payoff: remaining principal + 2% payoff fee
        deposit(settle, "600.00");
        activity(loan.getArrangementId(), new ActivityRequest(ActivityType.PAYOFF, null, null, null));
        Arrangement settled = arrangements.get(loan.getArrangementId());
        assertEquals(ArrangementState.SETTLED, settled.getState());
        assertEquals(0, bal(settled.getAccountNumber()).signum());
        assertEquals(RecordStatus.CLOSED, accounts.get(settled.getAccountNumber()).getRecordStatus());
        assertLedgerBalanced();
    }

    @Test
    void overdueLoanAndManualRepayment() {
        Customer c = newCustomer("LATEPAYER");
        String settle = openAccount(c.getId(), "CURRENT.ACCOUNT");
        deposit(settle, "50");
        Arrangement loan = book(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null, settle, new BigDecimal("1200"), 6,
                Map.of("LOANINSURANCE", Map.of("insured", "N", "reason", "Own policy"),
                       "SCHEDULE", Map.of("repaymentType", "LINEAR"))));
        BankTransaction w = txns.input(new TransactionRequest(TransactionType.CASH_WITHDRAWAL, settle, null,
                bal(settle), null, null), MAKER);
        txns.authorise(w.getReference(), CHECKER);

        LocalDate due = arrangements.schedule(loan.getArrangementId()).get(0).getDueDate();
        while (!dates.today().isAfter(due)) cob.run();
        assertEquals(Installment.Status.OVERDUE, arrangements.schedule(loan.getArrangementId()).get(0).getStatus());
        assertEquals(ArrangementState.OVERDUE, arrangements.get(loan.getArrangementId()).getState());

        deposit(settle, "500");
        activity(loan.getArrangementId(), new ActivityRequest(ActivityType.REPAY, null, null, null));
        assertEquals(Installment.Status.PAID, arrangements.schedule(loan.getArrangementId()).get(0).getStatus());
        assertEquals(ArrangementState.ACTIVE, arrangements.get(loan.getArrangementId()).getState());
        assertTrue(arrangements.activities(loan.getArrangementId()).stream().anyMatch(a -> a.getActivityType() == ActivityType.COLLECT));
        assertLedgerBalanced();
    }

    @Test
    void termDepositMaturesAndEarlyBreak() {
        Customer c = newCustomer("DEPOSITOR");
        String settle = openAccount(c.getId(), "SAVINGS.ACCOUNT");
        deposit(settle, "30000");
        Arrangement td = book(new ArrangementRequest("FIXED.DEPOSIT", c.getId(), null, settle, new BigDecimal("10000"), 3, null));
        assertEquals(new BigDecimal("10000.00"), bal(td.getAccountNumber()));
        assertEquals(AccountCategory.DEPOSIT, accounts.get(td.getAccountNumber()).getCategory());

        Arrangement broken = book(new ArrangementRequest("FIXED.DEPOSIT", c.getId(), null, settle, new BigDecimal("10000"), 12,
                Map.of("DEPOSITINT", Map.of("rate", "6"))));
        BigDecimal before = bal(settle);

        while (!dates.today().isAfter(td.getMaturityDate())) cob.run();
        Arrangement matured = arrangements.get(td.getArrangementId());
        assertEquals(ArrangementState.MATURED, matured.getState());
        long days = td.getMaturityDate().toEpochDay() - td.getStartDate().toEpochDay();
        BigDecimal interest = new BigDecimal("10000").multiply(new BigDecimal("5")).multiply(BigDecimal.valueOf(days))
                .divide(new BigDecimal("36500"), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal afterMaturity = bal(settle);
        // Savings interest is also credited at month ends, so compare the deposit payout leg only
        assertTrue(afterMaturity.subtract(before).compareTo(new BigDecimal("10000").add(interest)) >= 0);

        // Early break: 1% penalty (100) taken from the payout
        activity(broken.getArrangementId(), new ActivityRequest(ActivityType.PAYOFF, null, null, null));
        Arrangement b = arrangements.get(broken.getArrangementId());
        assertEquals(ArrangementState.SETTLED, b.getState());
        assertTrue(arrangements.activities(b.getArrangementId()).get(1).getResult().contains("charges 100.00"));
        assertLedgerBalanced();
    }

    @Test
    void accountCloseActivity() {
        Customer c = newCustomer("CLOSER");
        Arrangement acc = book(new ArrangementRequest("CURRENT.ACCOUNT", c.getId(), null, null, null, null, null));
        activity(acc.getArrangementId(), new ActivityRequest(ActivityType.CLOSE, null, null, null));
        assertEquals(ArrangementState.CLOSED, arrangements.get(acc.getArrangementId()).getState());
        assertEquals(RecordStatus.CLOSED, accounts.get(acc.getAccountNumber()).getRecordStatus());
    }
}
