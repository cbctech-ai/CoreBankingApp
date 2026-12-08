package com.corebank.mfi;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.arrangement.*;
import com.corebank.arrangement.ScheduleCalculator.Frequency;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.mfi.MfiRequests.GroupLoanRequest;
import com.corebank.mfi.MfiRequests.ShareRequest;
import com.corebank.product.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Group loans: checked against the RBI limits at input and again at authorisation; on authorisation every member's
 * share becomes a lending arrangement on the product, repaid on the centre's meeting dates, and is disbursed through
 * the accounting engine to the member's savings account (opened automatically if the member has none).
 */
@Service
@Transactional
public class GroupLoanService {

    /** Product used to open a savings account for a member who has none. */
    public static final String SAVINGS_PRODUCT = "SAVINGS.ACCOUNT";

    private final GroupLoanRepository loans;
    private final MfiSetupService setup;
    private final MfiRulesService rules;
    private final ArrangementService arrangements;
    private final ProductCatalogService catalog;
    private final AccountService accounts;
    private final IdGenerator ids;
    private final BankDateService dates;

    public GroupLoanService(GroupLoanRepository loans, MfiSetupService setup, MfiRulesService rules,
                            ArrangementService arrangements, ProductCatalogService catalog, AccountService accounts,
                            IdGenerator ids, BankDateService dates) {
        this.loans = loans;
        this.setup = setup;
        this.rules = rules;
        this.arrangements = arrangements;
        this.catalog = catalog;
        this.accounts = accounts;
        this.ids = ids;
        this.dates = dates;
    }

    public record LoanAssessment(String groupId, String productId, Frequency frequency, int instalments, LocalDate firstDueDate,
                                 BigDecimal rate, BigDecimal totalAmount, boolean passed,
                                 List<MfiRulesService.Assessment> members) {}

    /** Runs every check without saving anything. */
    @Transactional(readOnly = true)
    public LoanAssessment assess(GroupLoanRequest r) {
        return plan(r).assessment;
    }

    public GroupLoan input(GroupLoanRequest r, String user) {
        Plan p = plan(r);
        failIfAny(p.assessment);
        BorrowerGroup g = p.group;
        GroupLoan loan = new GroupLoan(ids.reference("GLN"), g.getId(), g.getCentreId(), p.product.getId(), p.currency);
        loan.setTermMonths(r.termMonths());
        loan.setInstalments(p.assessment.instalments());
        loan.setFrequency(p.assessment.frequency());
        loan.setFirstDueDate(p.assessment.firstDueDate());
        loan.setRate(r.rate());
        loan.setCycle((int) loans.findByGroupIdOrderByIdAsc(g.getId()).stream()
                .filter(l -> l.getStatus() == GroupLoan.Status.DISBURSED).count() + 1);
        for (int i = 0; i < r.shares().size(); i++) {
            ShareRequest s = r.shares().get(i);
            GroupLoanShare share = new GroupLoanShare(s.customerId(), s.amount(), blankToNull(s.settlementAccount()), s.purpose());
            share.setMonthlyInstalment(p.assessment.members().get(i).newMonthlyInstalment());
            loan.getShares().add(share);
        }
        loan.markInput(user);
        return loans.save(loan);
    }

    /** Second user approves: checks again, then books and disburses one arrangement per member. */
    public GroupLoan authorise(String id, String user) {
        GroupLoan loan = get(id);
        if (loan.getStatus() != GroupLoan.Status.PENDING) throw BusinessException.badRequest("Group loan " + id + " is " + loan.getStatus());
        loan.markAuthorised(user);
        LocalDate today = dates.today();
        if (!loan.getFirstDueDate().isAfter(today)) {
            throw BusinessException.badRequest("First due date " + loan.getFirstDueDate() + " has passed; reject and input the loan again");
        }
        List<ShareRequest> shares = loan.getShares().stream()
                .map(s -> new ShareRequest(s.getCustomerId(), s.getAmount(), s.getSettlementAccount(), s.getPurpose())).toList();
        Plan p = plan(new GroupLoanRequest(loan.getGroupId(), loan.getProductId(), loan.getTermMonths(), loan.getInstalments(),
                loan.getFirstDueDate(), loan.getRate(), shares));
        failIfAny(p.assessment);

        for (GroupLoanShare s : loan.getShares()) {
            String settlement = s.getSettlementAccount() != null ? s.getSettlementAccount()
                    : savingsAccount(s.getCustomerId(), loan.getCurrency(), loan.getInputter(), user);
            s.setSettlementAccount(settlement);
            Map<String, Map<String, String>> conds = new HashMap<>();
            Map<String, String> schedule = new HashMap<>();
            schedule.put("frequency", loan.getFrequency().name());
            schedule.put("firstDueDate", loan.getFirstDueDate().toString());
            schedule.put("instalments", String.valueOf(loan.getInstalments()));
            conds.put(p.scheduleProperty, schedule);
            if (loan.getRate() != null) conds.put(p.interestProperty, Map.of("rate", loan.getRate().toPlainString()));
            ArrangementActivity act = arrangements.create(new ArrangementRequest(loan.getProductId(), s.getCustomerId(),
                    loan.getCurrency(), settlement, s.getAmount(), loan.getTermMonths(), conds), loan.getInputter());
            arrangements.authorise(act.getReference(), user);
            s.setArrangementId(act.getArrangementId());
        }
        loan.setStatus(GroupLoan.Status.DISBURSED);
        loan.setDisbursedOn(today);
        return loan;
    }

    public GroupLoan reject(String id, String user) {
        GroupLoan loan = get(id);
        loan.markRejected(user);
        loan.setStatus(GroupLoan.Status.REJECTED);
        return loan;
    }

    @Transactional(readOnly = true)
    public GroupLoan get(String id) {
        return loans.findById(id).orElseThrow(() -> BusinessException.notFound("Group loan", id));
    }

    @Transactional(readOnly = true)
    public List<GroupLoan> list(String groupId) {
        return groupId == null || groupId.isBlank() ? loans.findAllByOrderByIdDesc() : loans.findByGroupIdOrderByIdAsc(groupId);
    }

    /** Disbursed loans of a group whose member arrangement is still running, as (share, arrangement) pairs. */
    @Transactional(readOnly = true)
    public List<Map.Entry<GroupLoanShare, Arrangement>> runningShares(String groupId) {
        List<Map.Entry<GroupLoanShare, Arrangement>> out = new ArrayList<>();
        for (GroupLoan l : loans.findByGroupIdOrderByIdAsc(groupId)) {
            if (l.getStatus() != GroupLoan.Status.DISBURSED) continue;
            for (GroupLoanShare s : l.getShares()) {
                Arrangement a = arrangements.get(s.getArrangementId());
                if (a.isRunning()) out.add(Map.entry(s, a));
            }
        }
        return out;
    }

    public boolean hasRunningLoan(String groupId, String customerId) {
        return runningShares(groupId).stream().anyMatch(e -> e.getKey().getCustomerId().equals(customerId));
    }

    // ---------------------------------------------------------------- internals

    private record Plan(BorrowerGroup group, Product product, String currency, String scheduleProperty,
                        String interestProperty, LoanAssessment assessment) {}

    private Plan plan(GroupLoanRequest r) {
        LocalDate today = dates.today();
        BorrowerGroup g = setup.group(r.groupId());
        if (g.getRecordStatus() != RecordStatus.LIVE) throw BusinessException.badRequest("Group " + g.getId() + " is not recognised (authorised) yet");
        Centre c = setup.centre(g.getCentreId());
        Product product = catalog.product(r.productId().toUpperCase());
        if (product.getLine() != ProductLine.LENDING) throw BusinessException.badRequest("Product " + product.getId() + " is not a loan product");
        String currency = product.getCurrencies().get(0);
        ProductVersion v = catalog.effective(product.getId(), today);
        ProductCondition sched = v.getConditions().stream().filter(x -> x.getPropertyClass() == PropertyClass.PAYMENT_SCHEDULE)
                .findFirst().orElseThrow(() -> BusinessException.badRequest("Product " + product.getId() + " has no payment schedule"));
        ProductCondition interest = v.getConditions().stream().filter(x -> x.getPropertyClass() == PropertyClass.INTEREST)
                .findFirst().orElse(null);
        if (r.termMonths() == null || r.termMonths() < 1) throw BusinessException.badRequest("Term in months is required");

        Frequency f = c.getMeetingFrequency();
        int count = r.instalments() != null ? r.instalments() : f.instalmentsIn(r.termMonths());
        if (count < 1) throw BusinessException.badRequest("Instalments must be at least 1");
        LocalDate firstDue = r.firstDueDate();
        if (firstDue == null) {
            firstDue = c.meetingOnOrAfter(f.next(today));
        } else if (!firstDue.isAfter(today) || !c.isMeetingDate(firstDue)) {
            throw BusinessException.badRequest("First due date " + firstDue + " must be a future meeting date of centre " + c.getId());
        }
        BigDecimal rate = r.rate() != null ? r.rate()
                : interest == null ? BigDecimal.ZERO : new Conditions(interest.getPropertyId(), PropertyClass.INTEREST, interest.getAttributes()).decimalOrZero("rate");
        ScheduleCalculator.Type type = ScheduleCalculator.Type.valueOf(
                Optional.ofNullable(sched.getAttributes().get("repaymentType")).orElse("ANNUITY"));

        Set<String> seen = new HashSet<>();
        List<MfiRulesService.Assessment> results = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (ShareRequest s : r.shares()) {
            if (!seen.add(s.customerId())) throw BusinessException.badRequest("Customer " + s.customerId() + " appears twice");
            if (s.amount() == null || s.amount().signum() <= 0) throw BusinessException.badRequest("Loan amount for " + s.customerId() + " must be positive");
            GroupMember m = setup.activeMember(g.getId(), s.customerId());
            if (hasRunningLoan(g.getId(), s.customerId())) {
                throw BusinessException.badRequest("Customer " + s.customerId() + " has not repaid the group's current loan cycle");
            }
            List<Installment> preview = ScheduleCalculator.build("PREVIEW", s.amount(), rate, count, firstDue, f, type, 1);
            BigDecimal maxInstalment = preview.stream().map(Installment::totalDue).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            results.add(rules.assess(m, s.amount(), f.monthlyEquivalent(maxInstalment)));
            total = total.add(s.amount());
        }
        boolean passed = results.stream().allMatch(MfiRulesService.Assessment::passed);
        return new Plan(g, product, currency, sched.getPropertyId(), interest == null ? null : interest.getPropertyId(),
                new LoanAssessment(g.getId(), product.getId(), f, count, firstDue, rate, total, passed, results));
    }

    private static void failIfAny(LoanAssessment a) {
        if (a.passed()) return;
        List<String> all = a.members().stream().flatMap(m -> m.failures().stream()).toList();
        throw BusinessException.badRequest("RBI microfinance checks failed: " + String.join("; ", all));
    }

    /** The member's live savings account in the currency, or a new one opened through the savings product. */
    private String savingsAccount(String customerId, String currency, String inputter, String authoriser) {
        Optional<Account> existing = accounts.byCustomer(customerId).stream()
                .filter(a -> a.getCategory() == AccountCategory.SAVINGS && a.getRecordStatus() == RecordStatus.LIVE
                        && a.getCurrency().equals(currency))
                .findFirst();
        if (existing.isPresent()) return existing.get().getAccountNumber();
        ArrangementActivity act = arrangements.create(new ArrangementRequest(SAVINGS_PRODUCT, customerId, currency, null, null, null, null), inputter);
        arrangements.authorise(act.getReference(), authoriser);
        return arrangements.get(act.getArrangementId()).getAccountNumber();
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
