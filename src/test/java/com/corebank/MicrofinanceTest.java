package com.corebank;

import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.accounting.AccountingReportService;
import com.corebank.arrangement.*;
import com.corebank.arrangement.ScheduleCalculator.Frequency;
import com.corebank.cob.CloseOfBusinessService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.RecordStatus;
import com.corebank.customer.Customer;
import com.corebank.customer.CustomerRequest;
import com.corebank.customer.CustomerService;
import com.corebank.mfi.*;
import com.corebank.mfi.MfiRequests.*;
import com.corebank.txn.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Microfinance group lending: hierarchy, centres, JLGs, RBI checks, group disbursement and centre collections. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:mfitest;DB_CLOSE_DELAY=-1")
class MicrofinanceTest {

    @Autowired CustomerService customers;
    @Autowired AccountService accounts;
    @Autowired TransactionService txns;
    @Autowired ArrangementService arrangements;
    @Autowired AccountingReportService reports;
    @Autowired CloseOfBusinessService cob;
    @Autowired BankDateService dates;
    @Autowired MfiSetupService setup;
    @Autowired GroupLoanService groupLoans;
    @Autowired CollectionService collections;

    private static int seq;

    private Customer customer(String mnemonic) {
        Customer c = customers.create(new CustomerRequest(mnemonic, mnemonic, null, Customer.CustomerType.INDIVIDUAL,
                LocalDate.of(1990, 1, 1), null, null, null, null, null, null, null, null, null, null), "ALICE");
        customers.authorise(c.getId(), "BOB");
        return c;
    }

    private Centre centre(String branch, DayOfWeek day, Frequency f) {
        Centre c = setup.createCentre(new CentreRequest("Centre " + (++seq), branch, "Village", "FO1", day, f, null), "ALICE");
        return setup.authoriseCentre(c.getId(), "BOB");
    }

    private String branch(String prefix) {
        setup.createUnit(new OrgUnitRequest(prefix + "R", "Region", OrgUnit.Level.REGION, null));
        setup.createUnit(new OrgUnitRequest(prefix + "A", "Area", OrgUnit.Level.AREA, prefix + "R"));
        setup.createUnit(new OrgUnitRequest(prefix + "B", "Branch", OrgUnit.Level.BRANCH, prefix + "A"));
        return prefix + "B";
    }

    /** A recognised JLG of n members, each with a household income of 180,000 a year and no other loans. */
    private BorrowerGroup jlg(Centre c, String prefix, int n) {
        List<MemberRequest> ms = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            ms.add(new MemberRequest(customer(prefix + i).getId(), null, new BigDecimal("180000"), BigDecimal.ZERO, BigDecimal.ZERO, 0));
        }
        BorrowerGroup g = setup.createGroup(new GroupRequest(prefix + " group", c.getId(), BorrowerGroup.GroupType.JLG, ms), "ALICE");
        return setup.authoriseGroup(g.getId(), "BOB");
    }

    private GroupLoanRequest loanFor(BorrowerGroup g, String amount) {
        List<ShareRequest> shares = setup.members(g.getId()).stream()
                .map(m -> new ShareRequest(m.getCustomerId(), new BigDecimal(amount), null, "Dairy")).toList();
        return new GroupLoanRequest(g.getId(), "JLG.LOAN", 12, null, null, null, shares);
    }

    private BigDecimal bal(String acc) { return accounts.get(acc).getBalance(); }

    private void runCobUntil(LocalDate d) {
        while (dates.today().isBefore(d)) cob.run();
    }

    @SuppressWarnings("unchecked")
    private void assertBooksBalance() {
        assertEquals(Boolean.TRUE, reports.trialBalance().get("balanced"));
        Map<String, Object> bs = reports.balanceSheet("USD");
        assertEquals(Boolean.TRUE, bs.get("balanced"), "balance sheet: " + bs);
        assertTrue(((List<?>) bs.get("unmapped")).isEmpty(), "unmapped GL lines: " + bs.get("unmapped"));
    }

    @Test
    void weeklyAndFortnightlySchedulesKeepTheWeekdayAndUsePeriodRates() {
        LocalDate first = LocalDate.of(2027, 1, 5); // a Tuesday
        List<Installment> weekly = ScheduleCalculator.build("X", new BigDecimal("52000"), new BigDecimal("26"),
                Frequency.WEEKLY.instalmentsIn(12), first, Frequency.WEEKLY, ScheduleCalculator.Type.ANNUITY, 1);
        assertEquals(52, weekly.size());
        assertTrue(weekly.stream().allMatch(i -> i.getDueDate().getDayOfWeek() == DayOfWeek.TUESDAY));
        assertEquals(51 * 7, ChronoUnit.DAYS.between(first, weekly.get(51).getDueDate()));
        assertEquals(0, new BigDecimal("52000").compareTo(weekly.stream().map(Installment::getPrincipalDue).reduce(BigDecimal.ZERO, BigDecimal::add)));
        assertEquals(new BigDecimal("260.00"), weekly.get(0).getInterestDue()); // 52000 x 26% / 52
        assertEquals(0, weekly.get(51).getClosingPrincipal().signum());

        List<Installment> fortnightly = ScheduleCalculator.build("X", new BigDecimal("26000"), new BigDecimal("26"),
                Frequency.FORTNIGHTLY.instalmentsIn(12), first, Frequency.FORTNIGHTLY, ScheduleCalculator.Type.LINEAR, 1);
        assertEquals(26, fortnightly.size());
        assertEquals(first.plusDays(14), fortnightly.get(1).getDueDate());
        assertEquals(new BigDecimal("1000.00"), fortnightly.get(0).getPrincipalDue());
        assertEquals(new BigDecimal("260.00"), fortnightly.get(0).getInterestDue()); // 26000 x 26% / 26
        assertEquals(new BigDecimal("1300.00"), Frequency.WEEKLY.monthlyEquivalent(new BigDecimal("300")));
    }

    @Test
    void hierarchyAndGroupRulesAreEnforced() {
        String b = branch("H");
        assertThrows(BusinessException.class, () -> setup.createUnit(new OrgUnitRequest("HX", "Bad", OrgUnit.Level.BRANCH, "HR")),
                "a branch must sit under an area");
        assertThrows(BusinessException.class, () -> setup.createCentre(
                new CentreRequest("Bad", "HA", null, null, DayOfWeek.MONDAY, null, null), "ALICE"), "centres belong to branches");
        assertEquals(List.of(b), setup.branchesUnder("HR"));

        Centre c = setup.createCentre(new CentreRequest("Ganga", b, "Rampur", "fo1", DayOfWeek.WEDNESDAY, Frequency.FORTNIGHTLY, null), "ALICE");
        assertEquals(DayOfWeek.WEDNESDAY, c.getFirstMeetingDate().getDayOfWeek());
        assertThrows(BusinessException.class, () -> setup.authoriseCentre(c.getId(), "ALICE"), "four eyes");
        setup.authoriseCentre(c.getId(), "BOB");
        LocalDate m0 = c.getFirstMeetingDate();
        assertTrue(c.isMeetingDate(m0.plusDays(28)));
        assertFalse(c.isMeetingDate(m0.plusDays(7)));
        assertEquals(m0.plusDays(14), c.meetingOnOrAfter(m0.plusDays(1)));

        Customer a = customer("HA1"), x = customer("HA2"), y = customer("HA3");
        BorrowerGroup g = setup.createGroup(new GroupRequest("Small", c.getId(), BorrowerGroup.GroupType.JLG, List.of(
                new MemberRequest(a.getId(), null, new BigDecimal("100000"), null, null, null),
                new MemberRequest(x.getId(), GroupMember.Role.LEADER, new BigDecimal("100000"), null, null, null),
                new MemberRequest(y.getId(), null, new BigDecimal("100000"), null, null, null))), "ALICE");
        assertEquals(GroupMember.Role.LEADER, setup.members(g.getId()).stream()
                .filter(m -> m.getCustomerId().equals(x.getId())).findFirst().orElseThrow().getRole());
        BusinessException small = assertThrows(BusinessException.class, () -> setup.authoriseGroup(g.getId(), "BOB"));
        assertTrue(small.getMessage().contains("4 to 10"), small.getMessage());

        // A borrower can be in only one group
        BorrowerGroup other = setup.createGroup(new GroupRequest("Other", c.getId(), BorrowerGroup.GroupType.JLG, List.of()), "ALICE");
        assertThrows(BusinessException.class, () -> setup.saveMember(other.getId(),
                new MemberRequest(a.getId(), null, null, null, null, null)));

        setup.saveMember(g.getId(), new MemberRequest(customer("HA4").getId(), null, new BigDecimal("90000"), null, null, null));
        assertEquals(RecordStatus.LIVE, setup.authoriseGroup(g.getId(), "BOB").getRecordStatus());

        // Loans need a recognised group
        assertThrows(BusinessException.class, () -> groupLoans.assess(new GroupLoanRequest(other.getId(), "JLG.LOAN", 12, null, null, null,
                List.of(new ShareRequest(a.getId(), new BigDecimal("10000"), null, null)))));
    }

    @Test
    void rbiChecksStopOverIndebtedBorrowers() {
        Centre c = centre(branch("R"), DayOfWeek.THURSDAY, Frequency.WEEKLY);
        BorrowerGroup g = jlg(c, "RB", 5);
        List<GroupMember> ms = setup.members(g.getId());
        String rich = ms.get(0).getCustomerId(), stretched = ms.get(1).getCustomerId(), many = ms.get(2).getCustomerId(),
                indebted = ms.get(3).getCustomerId(), fine = ms.get(4).getCustomerId();
        setup.saveMember(g.getId(), new MemberRequest(rich, null, new BigDecimal("350000"), null, null, null));
        setup.saveMember(g.getId(), new MemberRequest(stretched, null, null, new BigDecimal("6000"), new BigDecimal("40000"), 1));
        setup.saveMember(g.getId(), new MemberRequest(many, null, null, null, new BigDecimal("20000"), 3));
        setup.saveMember(g.getId(), new MemberRequest(indebted, null, null, new BigDecimal("1000"), new BigDecimal("180000"), 2));

        GroupLoanService.LoanAssessment a = groupLoans.assess(loanFor(g, "30000"));
        assertFalse(a.passed());
        assertEquals(Frequency.WEEKLY, a.frequency());
        assertEquals(52, a.instalments());
        assertEquals(DayOfWeek.THURSDAY, a.firstDueDate().getDayOfWeek());
        assertTrue(a.firstDueDate().isAfter(dates.today().plusDays(6)));
        Map<String, MfiRulesService.Assessment> by = new java.util.HashMap<>();
        a.members().forEach(m -> by.put(m.customerId(), m));

        assertTrue(by.get(rich).failures().get(0).contains("household income"), by.get(rich).failures().toString());
        // 30,000 over 52 weeks at 24% is about 664 a week = about 2,877 a month; plus 6,000 = 59% of 15,000
        assertTrue(by.get(stretched).failures().get(0).contains("% of monthly household income"), by.get(stretched).failures().toString());
        assertTrue(by.get(stretched).repaymentToIncomePct().compareTo(new BigDecimal("50")) > 0);
        assertTrue(by.get(many).failures().get(0).contains("4 microfinance lenders"), by.get(many).failures().toString());
        assertTrue(by.get(indebted).failures().get(0).contains("total microfinance debt would be 210000"), by.get(indebted).failures().toString());
        assertTrue(by.get(fine).passed(), by.get(fine).failures().toString());
        assertEquals(1, by.get(fine).lenders());

        BusinessException e = assertThrows(BusinessException.class, () -> groupLoans.input(loanFor(g, "30000"), "ALICE"));
        assertTrue(e.getMessage().startsWith("RBI microfinance checks failed"), e.getMessage());

        // Limits are configurable
        MfiParameters p = setup.parameters();
        p.setMaxIndebtedness(new BigDecimal("250000"));
        setup.updateParameters(p);
        assertTrue(groupLoans.assess(loanFor(g, "30000")).members().stream()
                .filter(m -> m.customerId().equals(indebted)).findFirst().orElseThrow().passed());
        p.setMaxIndebtedness(new BigDecimal("200000"));
        setup.updateParameters(p);
    }

    @Test
    void groupLoanIsDisbursedAndCollectedAtCentreMeetings() {
        Centre c = centre(branch("G"), DayOfWeek.TUESDAY, Frequency.WEEKLY);
        BorrowerGroup g = jlg(c, "GL", 5);
        BigDecimal cashBefore = bal(InternalAccounts.number(InternalAccounts.CASH, "USD"));

        GroupLoan loan = groupLoans.input(loanFor(g, "20000"), "ALICE");
        assertEquals(GroupLoan.Status.PENDING, loan.getStatus());
        assertEquals(0, new BigDecimal("100000").compareTo(loan.totalAmount()));
        assertEquals(1, loan.getCycle());
        assertThrows(BusinessException.class, () -> groupLoans.authorise(loan.getId(), "ALICE"), "four eyes");
        GroupLoan done = groupLoans.authorise(loan.getId(), "BOB");
        assertEquals(GroupLoan.Status.DISBURSED, done.getStatus());

        LocalDate firstDue = done.getFirstDueDate();
        assertEquals(DayOfWeek.TUESDAY, firstDue.getDayOfWeek());
        assertTrue(c.isMeetingDate(firstDue));
        List<String> loanIds = new ArrayList<>();
        int n = 0;
        for (GroupLoanShare s : done.getShares()) {
            Arrangement a = arrangements.get(s.getArrangementId());
            loanIds.add(a.getArrangementId());
            assertEquals(ArrangementState.ACTIVE, a.getState());
            assertEquals("JLG.LOAN", a.getProductId());
            assertNotNull(s.getSettlementAccount(), "savings account opened for the member");
            // Disbursed 20,000 less the 1% processing fee
            assertEquals(0, new BigDecimal("19800").compareTo(bal(s.getSettlementAccount())));
            List<Installment> sched = arrangements.schedule(a.getArrangementId());
            assertEquals(52, sched.size());
            assertEquals(firstDue, sched.get(0).getDueDate());
            assertEquals(firstDue.plusWeeks(51), a.getMaturityDate());
            assertEquals("WEEKLY", arrangements.currentConditions(a.getArrangementId()).get("SCHEDULE").get("frequency"));
            // Members take the loan in cash, except the fourth, who leaves it in savings
            if (n++ == 3) continue;
            txns.authorise(txns.input(new TransactionRequest(TransactionType.CASH_WITHDRAWAL, s.getSettlementAccount(), null,
                    new BigDecimal("19800"), null, null), "ALICE").getReference(), "BOB");
        }
        // The second cycle cannot start while the first is running
        assertThrows(BusinessException.class, () -> groupLoans.assess(loanFor(g, "10000")));
        assertThrows(BusinessException.class, () -> setup.removeMember(g.getId(), done.getShares().get(0).getCustomerId(),
                cust -> groupLoans.hasRunningLoan(g.getId(), cust)));

        runCobUntil(firstDue);
        CollectionService.CollectionSheet sheet = collections.sheet(c.getId(), null);
        assertTrue(sheet.meetingDay());
        assertEquals(1, sheet.groups().size());
        List<CollectionService.SheetRow> rows = sheet.groups().get(0).rows();
        assertEquals(5, rows.size());
        BigDecimal inst = rows.get(0).dueNow();
        assertTrue(inst.compareTo(new BigDecimal("400")) > 0 && inst.compareTo(new BigDecimal("500")) < 0, inst.toPlainString());
        assertEquals(1, rows.get(0).instalmentNo());
        assertEquals(0, inst.multiply(BigDecimal.valueOf(5)).compareTo(sheet.total()));

        // Member 1-2 pay in full, 3 pays part, 4 is absent, 5 pays 100 extra into savings
        List<EntryRequest> entries = List.of(
                new EntryRequest(loanIds.get(0), inst, true),
                new EntryRequest(loanIds.get(1), inst, true),
                new EntryRequest(loanIds.get(2), new BigDecimal("200"), true),
                new EntryRequest(loanIds.get(4), inst.add(new BigDecimal("100")), true));
        CentreMeeting m = collections.record(c.getId(), new MeetingRequest(null, "All well", entries), "FO1");
        assertEquals(4, m.getMembersPresent());
        assertEquals(5, m.getMembersExpected());
        assertThrows(BusinessException.class, () -> collections.record(c.getId(), new MeetingRequest(null, null, List.of()), "FO1"),
                "one meeting per centre per day");
        assertThrows(BusinessException.class, () -> collections.authorise(m.getId(), "FO1"), "four eyes");
        CentreMeeting posted = collections.authorise(m.getId(), "MANAGER");
        assertEquals(RecordStatus.LIVE, posted.getRecordStatus());

        BigDecimal collected = inst.multiply(BigDecimal.valueOf(3)).add(new BigDecimal("300"));
        assertEquals(0, collected.compareTo(posted.getTotalCollected()));
        // Internal account balances are credit-positive: paying out cash raises it, collecting cash lowers it
        assertEquals(0, cashBefore.add(new BigDecimal("79200")).subtract(collected)
                .compareTo(bal(InternalAccounts.number(InternalAccounts.CASH, "USD"))), "cash in from the meeting");
        assertEquals(Installment.Status.PAID, arrangements.schedule(loanIds.get(0)).get(0).getStatus());
        assertEquals(Installment.Status.DUE, arrangements.schedule(loanIds.get(2)).get(0).getStatus());
        assertEquals(0, new BigDecimal("100").compareTo(posted.getEntries().get(4).getToSavings()));
        assertEquals(0, new BigDecimal("100").compareTo(bal(done.getShares().get(4).getSettlementAccount())));
        assertTrue(arrangements.activities(loanIds.get(0)).stream()
                .anyMatch(act -> act.getActivityType() == ActivityType.REPAY && "MANAGER".equals(act.getAuthoriser())));

        // Overnight the unpaid instalments become overdue: PAR and collection efficiency.
        // Group loans are repaid at meetings only, so the absent member's savings are not touched.
        cob.run();
        assertEquals(ArrangementState.OVERDUE, arrangements.get(loanIds.get(3)).getState());
        assertEquals(0, new BigDecimal("19800").compareTo(bal(done.getShares().get(3).getSettlementAccount())));
        assertEquals(ArrangementState.ACTIVE, arrangements.get(loanIds.get(0)).getState());
        CollectionService.Portfolio p = collections.portfolio("GR");
        assertEquals(5, p.runningLoans());
        assertEquals(5, p.activeMembers());
        assertEquals(0, p.principalAtRisk().compareTo(arrangements.get(loanIds.get(2)).getOutstandingPrincipal()
                .add(arrangements.get(loanIds.get(3)).getOutstandingPrincipal())));
        assertTrue(p.parPct().compareTo(new BigDecimal("40")) > 0 && p.parPct().compareTo(new BigDecimal("41")) < 0, p.parPct().toPlainString());
        BigDecimal eff = inst.multiply(BigDecimal.valueOf(3)).add(new BigDecimal("200")).multiply(BigDecimal.valueOf(100))
                .divide(sheet.total(), 2, java.math.RoundingMode.HALF_UP);
        assertEquals(eff, p.collectionEfficiencyPct());

        // Next week's sheet carries the arrears
        runCobUntil(firstDue.plusWeeks(1));
        CollectionService.SheetRow absent = collections.sheet(c.getId(), null).groups().get(0).rows().stream()
                .filter(r -> r.arrangementId().equals(loanIds.get(3))).findFirst().orElseThrow();
        assertEquals(0, inst.compareTo(absent.overdue()));
        assertEquals(2, absent.instalmentNo());
        assertBooksBalance();
    }
}
