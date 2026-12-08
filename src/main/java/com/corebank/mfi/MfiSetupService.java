package com.corebank.mfi;

import com.corebank.arrangement.ScheduleCalculator.Frequency;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.customer.CustomerService;
import com.corebank.mfi.MfiRequests.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Office hierarchy, centres, groups, members and the microfinance limits. */
@Service
@Transactional
public class MfiSetupService {

    private final OrgUnitRepository units;
    private final CentreRepository centres;
    private final BorrowerGroupRepository groups;
    private final GroupMemberRepository members;
    private final MfiParametersRepository parameters;
    private final CustomerService customers;
    private final IdGenerator ids;
    private final BankDateService dates;

    public MfiSetupService(OrgUnitRepository units, CentreRepository centres, BorrowerGroupRepository groups,
                           GroupMemberRepository members, MfiParametersRepository parameters, CustomerService customers,
                           IdGenerator ids, BankDateService dates) {
        this.units = units;
        this.centres = centres;
        this.groups = groups;
        this.members = members;
        this.parameters = parameters;
        this.customers = customers;
        this.ids = ids;
        this.dates = dates;
    }

    // ---------------------------------------------------------------- hierarchy

    public OrgUnit createUnit(OrgUnitRequest r) {
        String id = r.id().toUpperCase();
        if (units.existsById(id)) throw BusinessException.badRequest("Office " + id + " already exists");
        OrgUnit.Level parentLevel = switch (r.level()) {
            case REGION -> null;
            case AREA -> OrgUnit.Level.REGION;
            case BRANCH -> OrgUnit.Level.AREA;
        };
        String parentId = r.parentId() == null || r.parentId().isBlank() ? null : r.parentId().toUpperCase();
        if (parentLevel == null && parentId != null) throw BusinessException.badRequest("A region has no parent office");
        if (parentLevel != null) {
            if (parentId == null) throw BusinessException.badRequest("A " + r.level() + " needs a parent " + parentLevel);
            OrgUnit p = unit(parentId);
            if (p.getLevel() != parentLevel) throw BusinessException.badRequest("The parent of a " + r.level() + " must be a " + parentLevel);
        }
        return units.save(new OrgUnit(id, r.name(), r.level(), parentId));
    }

    @Transactional(readOnly = true)
    public OrgUnit unit(String id) {
        return units.findById(id.toUpperCase()).orElseThrow(() -> BusinessException.notFound("Office", id));
    }

    @Transactional(readOnly = true)
    public List<OrgUnit> units() { return units.findAll(); }

    /** Branch ids under an office (the office itself if it is a branch); all branches when unitId is null. */
    @Transactional(readOnly = true)
    public List<String> branchesUnder(String unitId) {
        if (unitId == null || unitId.isBlank()) {
            return units.findAll().stream().filter(u -> u.getLevel() == OrgUnit.Level.BRANCH).map(OrgUnit::getId).toList();
        }
        List<String> out = new ArrayList<>();
        Deque<OrgUnit> todo = new ArrayDeque<>(List.of(unit(unitId)));
        while (!todo.isEmpty()) {
            OrgUnit u = todo.pop();
            if (u.getLevel() == OrgUnit.Level.BRANCH) out.add(u.getId());
            else todo.addAll(units.findByParentId(u.getId()));
        }
        return out;
    }

    // ---------------------------------------------------------------- centres

    public Centre createCentre(CentreRequest r, String user) {
        OrgUnit branch = unit(r.branchId());
        if (branch.getLevel() != OrgUnit.Level.BRANCH) throw BusinessException.badRequest("Centres belong to a branch, not a " + branch.getLevel());
        Frequency f = r.meetingFrequency() == null ? Frequency.WEEKLY : r.meetingFrequency();
        LocalDate first = r.firstMeetingDate();
        if (first == null) {
            if (r.meetingDay() == null) throw BusinessException.badRequest("Give a meeting day or a first meeting date");
            first = dates.today().with(TemporalAdjusters.nextOrSame(r.meetingDay()));
        } else if (r.meetingDay() != null && first.getDayOfWeek() != r.meetingDay()) {
            throw BusinessException.badRequest("First meeting date " + first + " is a " + first.getDayOfWeek() + ", not a " + r.meetingDay());
        }
        Centre c = new Centre(ids.reference("CEN"), r.name(), branch.getId(), f, first);
        c.setVillage(r.village());
        c.setFieldOfficer(r.fieldOfficer() == null ? null : r.fieldOfficer().toUpperCase());
        c.markInput(user);
        return centres.save(c);
    }

    public Centre authoriseCentre(String id, String user) {
        Centre c = centre(id);
        c.markAuthorised(user);
        return c;
    }

    @Transactional(readOnly = true)
    public Centre centre(String id) {
        return centres.findById(id).orElseThrow(() -> BusinessException.notFound("Centre", id));
    }

    @Transactional(readOnly = true)
    public List<Centre> centres(String unitId) {
        if (unitId == null || unitId.isBlank()) return centres.findAll();
        return branchesUnder(unitId).stream().flatMap(b -> centres.findByBranchId(b).stream()).toList();
    }

    // ---------------------------------------------------------------- groups and members

    public BorrowerGroup createGroup(GroupRequest r, String user) {
        Centre c = centre(r.centreId());
        if (c.getRecordStatus() != RecordStatus.LIVE) throw BusinessException.badRequest("Centre " + c.getId() + " is not authorised yet");
        BorrowerGroup g = new BorrowerGroup(ids.reference("GRP"), r.name(), c.getId(), r.type(), dates.today());
        g.markInput(user);
        groups.save(g);
        if (r.members() != null) for (MemberRequest m : r.members()) addMember(g, m);
        List<GroupMember> active = members.findByGroupIdAndActiveTrue(g.getId());
        if (!active.isEmpty() && active.stream().noneMatch(m -> m.getRole() == GroupMember.Role.LEADER)) {
            active.get(0).setRole(GroupMember.Role.LEADER);
        }
        checkMax(g, active.size());
        return g;
    }

    /** Adds a member, or updates the household assessment of an existing member. */
    public GroupMember saveMember(String groupId, MemberRequest r) {
        BorrowerGroup g = group(groupId);
        if (g.getRecordStatus() != RecordStatus.LIVE && g.getRecordStatus() != RecordStatus.UNAUTHORISED) {
            throw BusinessException.badRequest("Group " + groupId + " is " + g.getRecordStatus());
        }
        GroupMember m = addMember(g, r);
        checkMax(g, members.findByGroupIdAndActiveTrue(g.getId()).size());
        return m;
    }

    private GroupMember addMember(BorrowerGroup g, MemberRequest r) {
        customers.requireActive(r.customerId());
        GroupMember m = members.findByCustomerIdAndActiveTrue(r.customerId()).stream().findFirst().orElse(null);
        if (m != null && !m.getGroupId().equals(g.getId())) {
            throw BusinessException.badRequest("Customer " + r.customerId() + " is already a member of group " + m.getGroupId()
                    + "; a borrower can belong to one group only");
        }
        if (m == null) m = members.save(new GroupMember(g.getId(), r.customerId(), dates.today()));
        if (r.role() == GroupMember.Role.LEADER) {
            members.findByGroupIdAndActiveTrue(g.getId()).forEach(o -> o.setRole(GroupMember.Role.MEMBER));
            m.setRole(GroupMember.Role.LEADER);
        }
        if (r.annualHouseholdIncome() != null) {
            if (r.annualHouseholdIncome().signum() <= 0) throw BusinessException.badRequest("Household income must be positive");
            m.setAnnualHouseholdIncome(r.annualHouseholdIncome());
            m.setAssessedOn(dates.today());
        }
        if (r.monthlyExternalObligations() != null) m.setMonthlyExternalObligations(nonNegative("Monthly obligations", r.monthlyExternalObligations()));
        if (r.externalOutstanding() != null) m.setExternalOutstanding(nonNegative("Outstanding with other lenders", r.externalOutstanding()));
        if (r.otherLenders() != null) {
            if (r.otherLenders() < 0) throw BusinessException.badRequest("Number of other lenders cannot be negative");
            m.setOtherLenders(r.otherLenders());
        }
        return m;
    }

    private static BigDecimal nonNegative(String what, BigDecimal v) {
        if (v.signum() < 0) throw BusinessException.badRequest(what + " cannot be negative");
        return v;
    }

    /** Takes a member out of the group. Members with a running group loan must repay it first. */
    public GroupMember removeMember(String groupId, String customerId, java.util.function.Predicate<String> hasRunningLoan) {
        GroupMember m = members.findByGroupIdAndActiveTrue(groupId).stream().filter(x -> x.getCustomerId().equals(customerId))
                .findFirst().orElseThrow(() -> BusinessException.notFound("Active member", customerId + " of group " + groupId));
        if (hasRunningLoan.test(customerId)) throw BusinessException.badRequest("Customer " + customerId + " still has a running group loan");
        m.setActive(false);
        m.setLeftOn(dates.today());
        if (m.getRole() == GroupMember.Role.LEADER) {
            m.setRole(GroupMember.Role.MEMBER);
            members.findByGroupIdAndActiveTrue(groupId).stream().filter(x -> x != m).findFirst()
                    .ifPresent(x -> x.setRole(GroupMember.Role.LEADER));
        }
        return m;
    }

    private void checkMax(BorrowerGroup g, int size) {
        int max = parameters().maxMembers(g.getType());
        if (size > max) throw BusinessException.badRequest("A " + g.getType() + " can have at most " + max + " members");
    }

    /** Group recognition: a second user confirms the group is formed. Its size must be within the limits. */
    public BorrowerGroup authoriseGroup(String id, String user) {
        BorrowerGroup g = group(id);
        int size = members.findByGroupIdAndActiveTrue(id).size();
        MfiParameters p = parameters();
        if (size < p.minMembers(g.getType()) || size > p.maxMembers(g.getType())) {
            throw BusinessException.badRequest("A " + g.getType() + " needs " + p.minMembers(g.getType()) + " to "
                    + p.maxMembers(g.getType()) + " members; group " + id + " has " + size);
        }
        g.markAuthorised(user);
        return g;
    }

    public BorrowerGroup rejectGroup(String id, String user) {
        BorrowerGroup g = group(id);
        g.markRejected(user);
        members.findByGroupIdAndActiveTrue(id).forEach(m -> { m.setActive(false); m.setLeftOn(dates.today()); });
        return g;
    }

    @Transactional(readOnly = true)
    public BorrowerGroup group(String id) {
        return groups.findById(id).orElseThrow(() -> BusinessException.notFound("Group", id));
    }

    @Transactional(readOnly = true)
    public List<BorrowerGroup> groups(String centreId) {
        return centreId == null || centreId.isBlank() ? groups.findAll() : groups.findByCentreId(centreId);
    }

    @Transactional(readOnly = true)
    public List<GroupMember> members(String groupId) {
        group(groupId);
        return members.findByGroupIdAndActiveTrue(groupId);
    }

    @Transactional(readOnly = true)
    public GroupMember activeMember(String groupId, String customerId) {
        return members.findByGroupIdAndActiveTrue(groupId).stream().filter(m -> m.getCustomerId().equals(customerId)).findFirst()
                .orElseThrow(() -> BusinessException.badRequest("Customer " + customerId + " is not an active member of group " + groupId));
    }

    // ---------------------------------------------------------------- parameters

    public MfiParameters parameters() {
        return parameters.findById(MfiParameters.ID).orElseGet(() -> parameters.save(new MfiParameters()));
    }

    public MfiParameters updateParameters(MfiParameters r) {
        MfiParameters p = parameters();
        if (r.getMaxHouseholdIncome() != null) p.setMaxHouseholdIncome(r.getMaxHouseholdIncome());
        if (r.getMaxRepaymentToIncomePct() != null) p.setMaxRepaymentToIncomePct(r.getMaxRepaymentToIncomePct());
        if (r.getMaxIndebtedness() != null) p.setMaxIndebtedness(r.getMaxIndebtedness());
        p.setMaxLenders(r.getMaxLenders());
        p.setJlgMinMembers(r.getJlgMinMembers());
        p.setJlgMaxMembers(r.getJlgMaxMembers());
        p.setShgMinMembers(r.getShgMinMembers());
        p.setShgMaxMembers(r.getShgMaxMembers());
        if (p.getJlgMinMembers() < 2 || p.getJlgMinMembers() > p.getJlgMaxMembers()
                || p.getShgMinMembers() < 2 || p.getShgMinMembers() > p.getShgMaxMembers()) {
            throw BusinessException.badRequest("Group size limits are not valid");
        }
        if (p.getMaxLenders() < 0) throw BusinessException.badRequest("Maximum lenders cannot be negative");
        return p;
    }
}
