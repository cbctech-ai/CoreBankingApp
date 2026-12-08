package com.corebank;

import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.accounting.*;
import com.corebank.arrangement.*;
import com.corebank.cob.CloseOfBusinessService;
import com.corebank.common.BankDateService;
import com.corebank.customer.Customer;
import com.corebank.customer.CustomerRequest;
import com.corebank.customer.CustomerService;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerService;
import com.corebank.txn.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Value dating, daily accruals and multi-currency. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:partbtest;DB_CLOSE_DELAY=-1")
class AccountingPartBTest {

    @Autowired CustomerService customers;
    @Autowired AccountService accounts;
    @Autowired TransactionService txns;
    @Autowired ArrangementService arrangements;
    @Autowired AccountingService accounting;
    @Autowired AccountingReportService reports;
    @Autowired LedgerService ledger;
    @Autowired LendingEngine lending;
    @Autowired CloseOfBusinessService cob;
    @Autowired BankDateService dates;
    @Autowired FxService fx;
    @Autowired FxRevaluationService revaluation;

    private Customer customer(String mnemonic) {
        Customer c = customers.create(new CustomerRequest(mnemonic, mnemonic, null, Customer.CustomerType.INDIVIDUAL,
                LocalDate.of(1985, 1, 1), null, null, null, null, null, null, null, null, null, null), "ALICE");
        customers.authorise(c.getId(), "BOB");
        return c;
    }

    private Arrangement book(ArrangementRequest r) {
        ArrangementActivity a = arrangements.create(r, "ALICE");
        arrangements.authorise(a.getReference(), "BOB");
        return arrangements.get(a.getArrangementId());
    }

    private String account(String customerId, String currency) {
        return book(new ArrangementRequest("CURRENT.ACCOUNT", customerId, currency, null, null, null, null)).getAccountNumber();
    }

    private BankTransaction txn(TransactionRequest r) {
        return txns.authorise(txns.input(r, "ALICE").getReference(), "BOB");
    }

    private void cash(String acc, String amount) {
        txn(new TransactionRequest(TransactionType.CASH_DEPOSIT, null, acc, new BigDecimal(amount), null, null));
    }

    private BigDecimal bal(String acc) { return accounts.get(acc).getBalance(); }

    private BigDecimal internal(String code, String ccy) { return bal(InternalAccounts.number(code, ccy)); }

    private BigDecimal pl(String category, String ccy) {
        return ledger.plBalances().stream().filter(p -> p.getPlCategory().equals(category) && p.getCurrency().equals(ccy))
                .map(p -> p.getBalance()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @SuppressWarnings("unchecked")
    private void assertBooksBalance() {
        assertEquals(Boolean.TRUE, reports.trialBalance().get("balanced"));
        for (String ccy : List.of("USD", AccountingReportService.ALL)) {
            Map<String, Object> bs = reports.balanceSheet(ccy);
            assertEquals(Boolean.TRUE, bs.get("balanced"), ccy + " balance sheet: " + bs);
            assertTrue(((List<?>) bs.get("unmapped")).isEmpty(), "unmapped GL lines: " + bs.get("unmapped"));
        }
    }

    @Test
    void forwardValuedTransferWaitsForItsValueDateAndBackValuedEntriesKeepTheirDate() {
        Customer c = customer("VALUEDATE");
        String a = account(c.getId(), null), b = account(c.getId(), null);
        cash(a, "1000");
        LocalDate today = dates.today();

        BankTransaction fwd = txn(new TransactionRequest(TransactionType.TRANSFER, a, b, new BigDecimal("200"), null, null, today.plusDays(2)));
        AccountingEvent ev = accounting.bySource(fwd.getReference()).get(0);
        assertEquals(AccountingEvent.Status.PENDING_VALUE_DATE, ev.getStatus());
        assertEquals(0, bal(b).signum());
        assertTrue(ledger.byEvent(ev.getReference()).isEmpty());

        // A second forward transfer is withdrawn before its date: nothing is ever booked
        BankTransaction cancelled = txn(new TransactionRequest(TransactionType.TRANSFER, a, b, new BigDecimal("50"), null, null, today.plusDays(2)));
        txns.reverse(cancelled.getReference(), "BOB");
        assertEquals(AccountingEvent.Status.CANCELLED, accounting.bySource(cancelled.getReference()).get(0).getStatus());

        cob.run();
        assertEquals(AccountingEvent.Status.PENDING_VALUE_DATE, accounting.get(ev.getReference()).getStatus());
        cob.run();
        assertEquals(AccountingEvent.Status.POSTED, accounting.get(ev.getReference()).getStatus());
        assertEquals(new BigDecimal("200.00"), bal(b));
        assertEquals(new BigDecimal("800.00"), bal(a));
        assertTrue(ledger.byEvent(ev.getReference()).stream().allMatch(e -> e.getValueDate().equals(today.plusDays(2))));

        // Back-valued deposit: booked today, counted from its value date
        LocalDate now = dates.today();
        txn(new TransactionRequest(TransactionType.CASH_DEPOSIT, null, b, new BigDecimal("30"), null, null, now.minusDays(5)));
        assertEquals(new BigDecimal("230.00"), bal(b));
        assertEquals(0, ledger.valueDatedBalance(b, now.minusDays(6)).signum());
        assertEquals(0, ledger.valueDatedBalance(b, now.minusDays(5)).compareTo(new BigDecimal("30")));
        assertBooksBalance();
    }

    @Test
    void loanInterestAccruesDailyAndIsCollectedFromReceivable() {
        Customer c = customer("ACCRUER");
        String settle = account(c.getId(), null);
        cash(settle, "3000");
        BigDecimal incomeBefore = pl(AccountingSeeder.PL_LOAN_INTEREST, "USD");
        Arrangement loan = book(new ArrangementRequest("PERSONAL.LOAN", c.getId(), null, settle, new BigDecimal("12000"), 12,
                Map.of("LOANINSURANCE", Map.of("insured", "N", "reason", "Own policy"))));

        cob.run();
        BigDecimal dayOne = lending.accruedInterest(loan.getArrangementId());
        assertTrue(dayOne.signum() > 0, "one day of interest is accrued");
        assertEquals(0, pl(AccountingSeeder.PL_LOAN_INTEREST, "USD").subtract(incomeBefore).compareTo(dayOne));

        Installment first = arrangements.schedule(loan.getArrangementId()).get(0);
        while (!dates.today().isAfter(first.getDueDate())) cob.run();
        Installment paid = arrangements.schedule(loan.getArrangementId()).get(0);
        assertEquals(Installment.Status.PAID, paid.getStatus());
        assertEquals(paid.getInterestDue(), paid.getInterestAccrued(), "the whole instalment interest was accrued by its due date");
        // Receivable now holds only the days accrued on the second instalment; collection cleared the first
        BigDecimal left = lending.accruedInterest(loan.getArrangementId());
        assertEquals(0, internal(InternalAccounts.INTEREST_RECEIVABLE, "USD").negate().compareTo(left));
        assertTrue(left.compareTo(paid.getInterestDue()) < 0);
        // Income = first instalment's interest plus what is accrued on the second
        assertEquals(0, pl(AccountingSeeder.PL_LOAN_INTEREST, "USD").subtract(incomeBefore).compareTo(paid.getInterestDue().add(left)));

        // Payoff waives future interest: the accrual on it is released and the receivable is empty again
        cash(settle, "12000");
        arrangements.authorise(arrangements.input(loan.getArrangementId(), new ActivityRequest(ActivityType.PAYOFF, null, null, null), "ALICE")
                .getReference(), "BOB");
        assertEquals(0, internal(InternalAccounts.INTEREST_RECEIVABLE, "USD").signum());
        assertEquals(0, pl(AccountingSeeder.PL_LOAN_INTEREST, "USD").subtract(incomeBefore).compareTo(paid.getInterestDue()));
        assertBooksBalance();
    }

    @Test
    void depositInterestAccruesToPayableAndIsPaidFromItAtMaturity() {
        Customer c = customer("SAVER");
        String settle = account(c.getId(), null);
        cash(settle, "10000");
        BigDecimal payableBefore = internal(InternalAccounts.INTEREST_PAYABLE, "USD");
        Arrangement td = book(new ArrangementRequest("FIXED.DEPOSIT", c.getId(), null, settle, new BigDecimal("10000"), 3, null));

        cob.run();
        Arrangement after1 = arrangements.get(td.getArrangementId());
        assertTrue(after1.getInterestAccrued().signum() > 0);
        assertEquals(0, internal(InternalAccounts.INTEREST_PAYABLE, "USD").subtract(payableBefore).compareTo(after1.getInterestAccrued()));

        while (!dates.today().isAfter(td.getMaturityDate())) cob.run();
        Arrangement matured = arrangements.get(td.getArrangementId());
        assertEquals(ArrangementState.MATURED, matured.getState());
        assertEquals(0, matured.getInterestAccrued().signum());
        assertEquals(0, internal(InternalAccounts.INTEREST_PAYABLE, "USD").compareTo(payableBefore), "payable is fully used at maturity");
        long days = td.getMaturityDate().toEpochDay() - td.getStartDate().toEpochDay();
        BigDecimal interest = new BigDecimal("10000").multiply(new BigDecimal("5")).multiply(BigDecimal.valueOf(days))
                .divide(new BigDecimal("36500"), 2, java.math.RoundingMode.HALF_UP);
        assertEquals(0, bal(settle).compareTo(new BigDecimal("10000").add(interest)));
        assertBooksBalance();
    }

    @Test
    void crossCurrencyTransferGoesThroughPositionsAndIsRevalued() {
        Customer c = customer("GLOBETROTTER");
        String usd = account(c.getId(), "USD"), eur = account(c.getId(), "EUR");
        cash(usd, "1000");
        assertNotEquals(BigDecimal.ONE, fx.mid("EUR", dates.today()));

        BankTransaction t = txn(new TransactionRequest(TransactionType.TRANSFER, usd, eur, new BigDecimal("100"), null, null));
        // Customer buys EUR at mid 1.08 plus 0.5% spread: 100 / 1.0854 = 92.13
        assertEquals(new BigDecimal("92.13"), t.getCreditAmount());
        assertEquals(new BigDecimal("92.13"), bal(eur));
        assertEquals(new BigDecimal("900.00"), bal(usd));
        assertEquals(new BigDecimal("100.00"), internal(InternalAccounts.POSITION, "USD"));
        assertEquals(new BigDecimal("-92.13"), internal(InternalAccounts.POSITION, "EUR"));
        LedgerEntry eurLeg = ledger.byEvent(accounting.bySource(t.getReference()).get(0).getReference()).stream()
                .filter(e -> e.getAccountNumber() != null && e.getAccountNumber().equals(eur)).findFirst().orElseThrow();
        assertEquals(new BigDecimal("99.50"), eurLeg.getAmountLcy()); // 92.13 x 1.08
        // The spread is the bank's margin, recognised by revaluation
        assertEquals(new BigDecimal("0.50"), revaluation.revalue(dates.today()));
        assertEquals(0, ((BigDecimal) revaluation.positions(dates.today()).get("unrealisedLcy")).signum());

        // EUR strengthens: the short EUR position loses 92.13 x 0.02 = 1.84
        fx.setRate("EUR", dates.today(), new BigDecimal("1.10"), new BigDecimal("0.5"), "TREASURY");
        assertEquals(new BigDecimal("-1.84"), revaluation.revalue(dates.today()));
        assertEquals(new BigDecimal("-1.34"), pl(AccountingSeeder.PL_FX, "USD"));
        assertEquals(0, ((BigDecimal) revaluation.positions(dates.today()).get("unrealisedLcy")).signum());

        // Reversal brings both currencies back
        txns.reverse(t.getReference(), "BOB");
        assertEquals(0, bal(eur).signum());
        assertEquals(new BigDecimal("1000.00"), bal(usd));
        assertBooksBalance();
    }
}
