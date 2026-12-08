package com.corebank.mfi;

import com.corebank.account.AccountService;
import com.corebank.accounting.AccountingService;
import com.corebank.accounting.EventRequest;
import com.corebank.accounting.Events;
import com.corebank.arrangement.Arrangement;
import com.corebank.arrangement.ArrangementService;
import com.corebank.arrangement.ArrangementState;
import com.corebank.arrangement.Installment;
import com.corebank.arrangement.LendingEngine;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.customer.CustomerService;
import com.corebank.mfi.MfiRequests.EntryRequest;
import com.corebank.mfi.MfiRequests.MeetingRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** Collection sheets for centre meetings, posting of what was collected, and the portfolio report. */
@Service
@Transactional
public class CollectionService {

    private final MfiSetupService setup;
    private final GroupLoanService groupLoans;
    private final ArrangementService arrangements;
    private final AccountingService accounting;
    private final AccountService accounts;
    private final CustomerService customers;
    private final CentreMeetingRepository meetings;
    private final IdGenerator ids;
    private final BankDateService dates;

    public CollectionService(MfiSetupService setup, GroupLoanService groupLoans, ArrangementService arrangements,
                             AccountingService accounting, AccountService accounts, CustomerService customers,
                             CentreMeetingRepository meetings, IdGenerator ids, BankDateService dates) {
        this.setup = setup;
        this.groupLoans = groupLoans;
        this.arrangements = arrangements;
        this.accounting = accounting;
        this.accounts = accounts;
        this.customers = customers;
        this.meetings = meetings;
        this.ids = ids;
        this.dates = dates;
    }

    // ---------------------------------------------------------------- collection sheet

    /** overdue: instalments due before the meeting date; dueNow: instalments due on it; total: both. */
    public record SheetRow(String customerId, String name, String role, String arrangementId, int instalmentNo,
                           BigDecimal overdue, BigDecimal dueNow, BigDecimal total, BigDecimal outstandingPrincipal,
                           String savingsAccount, BigDecimal savingsBalance, ArrangementState state) {}

    public record GroupSheet(String groupId, String name, String type, List<SheetRow> rows, BigDecimal total) {}

    public record CollectionSheet(String centreId, String centreName, String fieldOfficer, LocalDate meetingDate,
                                  boolean meetingDay, LocalDate nextMeeting, List<GroupSheet> groups, BigDecimal total) {}

    @Transactional(readOnly = true)
    public CollectionSheet sheet(String centreId, LocalDate date) {
        Centre c = setup.centre(centreId);
        LocalDate d = date != null ? date : dates.today();
        List<GroupSheet> out = new ArrayList<>();
        BigDecimal grand = BigDecimal.ZERO;
        for (BorrowerGroup g : setup.groups(centreId)) {
            if (g.getRecordStatus() != RecordStatus.LIVE) continue;
            Map<String, GroupMember> byCustomer = new HashMap<>();
            setup.members(g.getId()).forEach(m -> byCustomer.put(m.getCustomerId(), m));
            List<SheetRow> rows = new ArrayList<>();
            for (var e : groupLoans.runningShares(g.getId())) {
                Arrangement a = e.getValue();
                List<Installment> unpaid = arrangements.schedule(a.getArrangementId()).stream()
                        .filter(i -> i.getStatus() != Installment.Status.PAID && !i.getDueDate().isAfter(d)).toList();
                BigDecimal overdue = unpaid.stream().filter(i -> i.getDueDate().isBefore(d)).map(Installment::outstanding)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal now = unpaid.stream().filter(i -> i.getDueDate().equals(d)).map(Installment::outstanding)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                int no = unpaid.stream().filter(i -> i.getDueDate().equals(d)).mapToInt(Installment::getNumber).findFirst().orElse(0);
                GroupMember m = byCustomer.get(a.getCustomerId());
                rows.add(new SheetRow(a.getCustomerId(), customers.get(a.getCustomerId()).getShortName(),
                        m == null ? "" : m.getRole().name(), a.getArrangementId(), no, overdue, now, overdue.add(now),
                        a.getOutstandingPrincipal(), a.getSettlementAccount(), accounts.get(a.getSettlementAccount()).getBalance(),
                        a.getState()));
            }
            BigDecimal total = rows.stream().map(SheetRow::total).reduce(BigDecimal.ZERO, BigDecimal::add);
            grand = grand.add(total);
            out.add(new GroupSheet(g.getId(), g.getName(), g.getType().name(), rows, total));
        }
        return new CollectionSheet(c.getId(), c.getName(), c.getFieldOfficer(), d, c.isMeetingDate(d),
                c.meetingOnOrAfter(d.plusDays(c.isMeetingDate(d) ? 1 : 0)), out, grand);
    }

    // ---------------------------------------------------------------- meetings

    /** The field officer records attendance and collections; postings wait for a second user. */
    public CentreMeeting record(String centreId, MeetingRequest r, String user) {
        Centre c = setup.centre(centreId);
        if (c.getRecordStatus() != RecordStatus.LIVE) throw BusinessException.badRequest("Centre " + centreId + " is not authorised");
        LocalDate today = dates.today();
        LocalDate d = r.meetingDate() != null ? r.meetingDate() : today;
        if (d.isAfter(today)) throw BusinessException.badRequest("Meeting date " + d + " is in the future");
        boolean exists = meetings.findByCentreIdOrderByMeetingDateDesc(centreId).stream()
                .anyMatch(m -> m.getMeetingDate().equals(d) && m.getRecordStatus() != RecordStatus.REVERSED);
        if (exists) throw BusinessException.badRequest("A meeting of centre " + centreId + " on " + d + " is already recorded");

        CollectionSheet sheet = sheet(centreId, d);
        Map<String, EntryRequest> given = new LinkedHashMap<>();
        if (r.entries() != null) {
            for (EntryRequest e : r.entries()) {
                if (given.put(e.arrangementId(), e) != null) throw BusinessException.badRequest("Loan " + e.arrangementId() + " is given twice");
                if (e.collected() != null && e.collected().signum() < 0) throw BusinessException.badRequest("Collected amount cannot be negative");
            }
        }
        CentreMeeting m = new CentreMeeting(ids.reference("MTG"), centreId, d);
        BigDecimal due = BigDecimal.ZERO, collected = BigDecimal.ZERO;
        int present = 0, expected = 0;
        for (GroupSheet g : sheet.groups()) {
            for (SheetRow row : g.rows()) {
                MeetingEntry entry = new MeetingEntry(g.groupId(), row.customerId(), row.arrangementId(), row.savingsAccount(), row.total());
                EntryRequest e = given.remove(row.arrangementId());
                BigDecimal amt = e == null || e.collected() == null ? BigDecimal.ZERO : e.collected().setScale(2, RoundingMode.HALF_UP);
                entry.setCollected(amt);
                entry.setAttended(e != null && (e.attended() == null ? amt.signum() > 0 : e.attended()));
                m.getEntries().add(entry);
                due = due.add(row.total());
                collected = collected.add(amt);
                expected++;
                if (entry.isAttended()) present++;
            }
        }
        if (!given.isEmpty()) throw BusinessException.badRequest("Loans not on this centre's collection sheet: " + given.keySet());
        m.setTotalDue(due);
        m.setTotalCollected(collected);
        m.setMembersExpected(expected);
        m.setMembersPresent(present);
        m.setNotes(r.notes());
        m.markInput(user);
        return meetings.save(m);
    }

    /**
     * Posts the meeting: each amount collected is paid into the member's savings account (cash at the centre),
     * then applied to what the loan has due; anything above that stays in savings.
     */
    public CentreMeeting authorise(String id, String user) {
        CentreMeeting m = meeting(id);
        m.markAuthorised(user);
        for (MeetingEntry e : m.getEntries()) {
            if (e.getCollected().signum() == 0) {
                e.setResult("Nothing collected");
                continue;
            }
            Arrangement a = arrangements.get(e.getArrangementId());
            accounting.raise(EventRequest.of(Events.MFI_COLLECTION, a.getCurrency()).source(m.getId())
                    .narrative("Centre " + m.getCentreId() + " meeting " + m.getMeetingDate() + " " + e.getCustomerId())
                    .role("CUSTOMER", e.getSavingsAccount()).amount("PRINCIPAL", e.getCollected()).build());
            BigDecimal due = a.isRunning() ? arrangements.amountDue(a.getArrangementId()) : BigDecimal.ZERO;
            BigDecimal repay = e.getCollected().min(due);
            String result = "";
            if (repay.signum() > 0) {
                LendingEngine.RepaymentResult r = arrangements.collect(a.getArrangementId(), repay, m.getInputter(), user, "Centre meeting " + m.getId());
                result = r.toString();
            }
            e.setRepaid(repay);
            e.setToSavings(e.getCollected().subtract(repay));
            if (e.getToSavings().signum() > 0) result += (result.isEmpty() ? "" : "; ") + e.getToSavings().toPlainString() + " kept in savings";
            e.setResult(result);
        }
        m.setPostedOn(dates.today());
        return m;
    }

    public CentreMeeting reject(String id, String user) {
        CentreMeeting m = meeting(id);
        m.markRejected(user);
        return m;
    }

    @Transactional(readOnly = true)
    public CentreMeeting meeting(String id) {
        return meetings.findById(id).orElseThrow(() -> BusinessException.notFound("Meeting", id));
    }

    @Transactional(readOnly = true)
    public List<CentreMeeting> meetings(String centreId) {
        return centreId == null || centreId.isBlank() ? meetings.findAll() : meetings.findByCentreIdOrderByMeetingDateDesc(centreId);
    }

    // ---------------------------------------------------------------- portfolio

    /**
     * PAR (portfolio at risk): principal outstanding on loans with any overdue instalment, as a share of all principal
     * outstanding. Collection efficiency: amount collected at posted meetings over the amount due at them.
     */
    public record CentreStats(String branchId, String centreId, String centreName, int groups, int activeMembers,
                              int runningLoans, BigDecimal outstandingPrincipal, BigDecimal principalAtRisk, BigDecimal parPct,
                              BigDecimal dueAtMeetings, BigDecimal collectedAtMeetings, BigDecimal collectionEfficiencyPct) {}

    public record Portfolio(String unitId, LocalDate asOf, List<CentreStats> centres, int activeMembers, int runningLoans,
                            BigDecimal outstandingPrincipal, BigDecimal principalAtRisk, BigDecimal parPct,
                            BigDecimal collectionEfficiencyPct) {}

    @Transactional(readOnly = true)
    public Portfolio portfolio(String unitId) {
        List<CentreStats> stats = new ArrayList<>();
        for (Centre c : setup.centres(unitId)) {
            int groups = 0, members = 0, loans = 0;
            BigDecimal out = BigDecimal.ZERO, risk = BigDecimal.ZERO;
            for (BorrowerGroup g : setup.groups(c.getId())) {
                if (g.getRecordStatus() != RecordStatus.LIVE) continue;
                groups++;
                members += setup.members(g.getId()).size();
                for (var e : groupLoans.runningShares(g.getId())) {
                    loans++;
                    out = out.add(e.getValue().getOutstandingPrincipal());
                    if (e.getValue().getState() == ArrangementState.OVERDUE) risk = risk.add(e.getValue().getOutstandingPrincipal());
                }
            }
            BigDecimal due = BigDecimal.ZERO, got = BigDecimal.ZERO;
            for (CentreMeeting m : meetings.findByCentreIdOrderByMeetingDateDesc(c.getId())) {
                if (m.getRecordStatus() != RecordStatus.LIVE) continue;
                due = due.add(m.getTotalDue());
                got = got.add(m.getEntries().stream().map(MeetingEntry::getRepaid).reduce(BigDecimal.ZERO, BigDecimal::add));
            }
            stats.add(new CentreStats(c.getBranchId(), c.getId(), c.getName(), groups, members, loans, out, risk, pct(risk, out),
                    due, got, pct(got, due)));
        }
        BigDecimal out = sum(stats, CentreStats::outstandingPrincipal), risk = sum(stats, CentreStats::principalAtRisk);
        return new Portfolio(unitId, dates.today(), stats, stats.stream().mapToInt(CentreStats::activeMembers).sum(),
                stats.stream().mapToInt(CentreStats::runningLoans).sum(), out, risk, pct(risk, out),
                pct(sum(stats, CentreStats::collectedAtMeetings), sum(stats, CentreStats::dueAtMeetings)));
    }

    private static BigDecimal sum(List<CentreStats> l, java.util.function.Function<CentreStats, BigDecimal> f) {
        return l.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal pct(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO : part.multiply(BigDecimal.valueOf(100)).divide(whole, 2, RoundingMode.HALF_UP);
    }
}
