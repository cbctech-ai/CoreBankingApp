package com.corebank;

import com.corebank.account.AccountService;
import com.corebank.accounting.*;
import com.corebank.arrangement.*;
import com.corebank.customer.Customer;
import com.corebank.customer.CustomerRequest;
import com.corebank.customer.CustomerService;
import com.corebank.common.BusinessException;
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

import static com.corebank.ledger.LedgerEntry.Side.CREDIT;
import static com.corebank.ledger.LedgerEntry.Side.DEBIT;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:accountingtest;DB_CLOSE_DELAY=-1")
class AccountingEngineTest {

    @Autowired CustomerService customers;
    @Autowired AccountService accounts;
    @Autowired TransactionService txns;
    @Autowired ArrangementService arrangements;
    @Autowired AccountingService accounting;
    @Autowired AccountingReportService reports;
    @Autowired LedgerService ledger;

    private String openCurrent(String mnemonic, Map<String, Map<String, String>> conds) {
        Customer c = customers.create(new CustomerRequest(mnemonic, mnemonic, null, Customer.CustomerType.INDIVIDUAL,
                LocalDate.of(1985, 1, 1), null, null, null, null, null, null, null, null, null, null), "ALICE");
        customers.authorise(c.getId(), "BOB");
        ArrangementActivity a = arrangements.create(new ArrangementRequest("CURRENT.ACCOUNT", c.getId(), null, null, null, null, conds), "ALICE");
        arrangements.authorise(a.getReference(), "BOB");
        return arrangements.get(a.getArrangementId()).getAccountNumber();
    }

    private BankTransaction txn(TransactionType type, String dr, String cr, String amount, String charge) {
        BankTransaction t = txns.input(new TransactionRequest(type, dr, cr, new BigDecimal(amount),
                charge == null ? null : new BigDecimal(charge), null), "ALICE");
        return txns.authorise(t.getReference(), "BOB");
    }

    private BigDecimal pl(String category) {
        return ledger.plBalances().stream().filter(p -> p.getPlCategory().equals(category))
                .map(p -> p.getBalance()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void eventProducesCodedAccountAndPlEntriesAndReversesAsOne() {
        String acc = openCurrent("ACCT1", null);
        BigDecimal feesBefore = pl(AccountingSeeder.PL_FEES);
        BankTransaction t = txn(TransactionType.CASH_DEPOSIT, null, acc, "1000", "10");

        List<AccountingEvent> evs = accounting.bySource(t.getReference());
        assertEquals(1, evs.size());
        assertEquals(Events.CASH_DEPOSIT, evs.get(0).getEventType());
        List<LedgerEntry> entries = ledger.byEvent(evs.get(0).getReference());
        assertEquals(4, entries.size());
        assertEquals(1, entries.stream().filter(e -> e.getEntryType() == LedgerEntry.EntryType.PL).count());
        assertTrue(entries.stream().allMatch(e -> e.getTransactionCode() != null));
        assertEquals(new BigDecimal("990.00"), accounts.get(acc).getBalance());
        assertEquals(0, pl(AccountingSeeder.PL_FEES).subtract(feesBefore).compareTo(new BigDecimal("10")));

        txns.reverse(t.getReference(), "BOB");
        assertEquals(AccountingEvent.Status.REVERSED, accounting.get(evs.get(0).getReference()).getStatus());
        assertEquals(0, accounts.get(acc).getBalance().signum());
        assertEquals(0, pl(AccountingSeeder.PL_FEES).compareTo(feesBefore));
        assertEquals(Boolean.TRUE, reports.trialBalance().get("balanced"));
    }

    @Test
    void rulesAreConfigurableAndValidated() {
        // Unbalanced: one debit, no credit for the amount type
        assertThrows(BusinessException.class, () -> accounting.defineRules("TEST.BAD", List.of(
                new AccountingService.RuleLeg(DEBIT, "ROLE:CUSTOMER", "PRINCIPAL", null, false),
                new AccountingService.RuleLeg(DEBIT, "INTERNAL:SUSPENSE", "PRINCIPAL", null, false))));
        // Unknown P&L category
        assertThrows(BusinessException.class, () -> accounting.defineRules("TEST.BAD", List.of(
                new AccountingService.RuleLeg(DEBIT, "ROLE:CUSTOMER", "FEE", null, false),
                new AccountingService.RuleLeg(CREDIT, "PL:NOPE", "FEE", null, false))));

        // A new event type for a module that does not exist yet: suspense clearing to a customer account
        accounting.defineRules("SUSPENSE.CLEAR", List.of(
                new AccountingService.RuleLeg(DEBIT, "INTERNAL:SUSPENSE", "AMOUNT", "110", false),
                new AccountingService.RuleLeg(CREDIT, "ROLE:BENEFICIARY", "AMOUNT", "110", false)));
        String acc = openCurrent("ACCT2", null);
        AccountingEvent e = accounting.raise(EventRequest.of("SUSPENSE.CLEAR", "USD").role("BENEFICIARY", acc)
                .amount("AMOUNT", new BigDecimal("75")).build());
        assertEquals(new BigDecimal("75.00"), accounts.get(acc).getBalance());
        assertEquals(2, ledger.byEvent(e.getReference()).size());

        // An amount with no rule to book it is refused rather than silently dropped
        assertThrows(BusinessException.class, () -> accounting.raise(EventRequest.of("SUSPENSE.CLEAR", "USD")
                .role("BENEFICIARY", acc).amount("AMOUNT", BigDecimal.ONE).amount("TAX", BigDecimal.ONE).build()));
        // Unknown event type
        assertThrows(BusinessException.class, () -> accounting.raise(EventRequest.of("NO.SUCH.EVENT", "USD")
                .amount("AMOUNT", BigDecimal.ONE).build()));
        // Missing role account
        assertThrows(BusinessException.class, () -> accounting.raise(EventRequest.of("SUSPENSE.CLEAR", "USD")
                .amount("AMOUNT", BigDecimal.ONE).build()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void glMappingBalanceSheetAndProfitAndLoss() {
        String a = openCurrent("ACCT3", Map.of("OVERDRAFT", Map.of("overdraftLimit", "500")));
        String b = openCurrent("ACCT4", null);
        txn(TransactionType.CASH_DEPOSIT, null, b, "1000", null);
        txn(TransactionType.TRANSFER, a, b, "300", "5"); // a goes overdrawn by 305

        assertEquals(new BigDecimal("-305.00"), accounts.get(a).getBalance());
        assertEquals("GL1150", reports.glLineFor(accounts.get(a)), "overdrawn current account is an asset");
        assertEquals("GL2000", reports.glLineFor(accounts.get(b)));

        Map<String, Object> bs = reports.balanceSheet("USD");
        assertEquals(Boolean.TRUE, bs.get("balanced"));
        List<Map<String, Object>> assets = (List<Map<String, Object>>) bs.get("assets");
        assertTrue(assets.stream().anyMatch(r -> r.get("glLine").equals("GL1150")));

        Map<String, Object> pnl = reports.profitAndLoss("USD");
        BigDecimal net = (BigDecimal) pnl.get("netProfit");
        assertEquals(0, net.compareTo((BigDecimal) bs.get("currentPeriodProfit")));
    }
}
