package com.corebank.mfi;

import com.corebank.common.CurrentUser;
import com.corebank.common.RecordStatus;
import com.corebank.mfi.MfiRequests.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Microfinance: offices, centres, groups, group loans, centre meetings and the portfolio report. */
@RestController
@RequestMapping("/api/mfi")
public class MfiController {

    private final MfiSetupService setup;
    private final GroupLoanService loans;
    private final CollectionService collections;

    public MfiController(MfiSetupService setup, GroupLoanService loans, CollectionService collections) {
        this.setup = setup;
        this.loans = loans;
        this.collections = collections;
    }

    private static String u(String header) { return CurrentUser.of(header); }

    // offices
    @PostMapping("/offices") @ResponseStatus(HttpStatus.CREATED)
    public OrgUnit createOffice(@Valid @RequestBody OrgUnitRequest r) { return setup.createUnit(r); }

    @GetMapping("/offices")
    public List<OrgUnit> offices() { return setup.units(); }

    // parameters
    @GetMapping("/parameters")
    public MfiParameters parameters() { return setup.parameters(); }

    @PutMapping("/parameters")
    public MfiParameters updateParameters(@RequestBody MfiParameters p) { return setup.updateParameters(p); }

    // centres
    @PostMapping("/centres") @ResponseStatus(HttpStatus.CREATED)
    public Centre createCentre(@Valid @RequestBody CentreRequest r, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return setup.createCentre(r, u(user));
    }

    @GetMapping("/centres")
    public List<Centre> centres(@RequestParam(required = false) String officeId) { return setup.centres(officeId); }

    @GetMapping("/centres/{id}")
    public Centre centre(@PathVariable String id) { return setup.centre(id); }

    @PostMapping("/centres/{id}/authorise")
    public Centre authoriseCentre(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return setup.authoriseCentre(id, u(user));
    }

    @GetMapping("/centres/{id}/collection-sheet")
    public CollectionService.CollectionSheet sheet(@PathVariable String id,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return collections.sheet(id, date);
    }

    @PostMapping("/centres/{id}/meetings") @ResponseStatus(HttpStatus.CREATED)
    public CentreMeeting recordMeeting(@PathVariable String id, @Valid @RequestBody MeetingRequest r,
                                       @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return collections.record(id, r, u(user));
    }

    @GetMapping("/meetings")
    public List<CentreMeeting> meetings(@RequestParam(required = false) String centreId) { return collections.meetings(centreId); }

    @GetMapping("/meetings/{id}")
    public CentreMeeting meeting(@PathVariable String id) { return collections.meeting(id); }

    @PostMapping("/meetings/{id}/authorise")
    public CentreMeeting authoriseMeeting(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return collections.authorise(id, u(user));
    }

    @PostMapping("/meetings/{id}/reject")
    public CentreMeeting rejectMeeting(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return collections.reject(id, u(user));
    }

    // groups
    @PostMapping("/groups") @ResponseStatus(HttpStatus.CREATED)
    public BorrowerGroup createGroup(@Valid @RequestBody GroupRequest r, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return setup.createGroup(r, u(user));
    }

    @GetMapping("/groups")
    public List<BorrowerGroup> groups(@RequestParam(required = false) String centreId) { return setup.groups(centreId); }

    @GetMapping("/groups/{id}")
    public BorrowerGroup group(@PathVariable String id) { return setup.group(id); }

    @GetMapping("/groups/{id}/members")
    public List<GroupMember> members(@PathVariable String id) { return setup.members(id); }

    /** Adds a member or updates a member's household assessment. */
    @PostMapping("/groups/{id}/members")
    public GroupMember saveMember(@PathVariable String id, @Valid @RequestBody MemberRequest r) { return setup.saveMember(id, r); }

    @PostMapping("/groups/{id}/members/{customerId}/leave")
    public GroupMember leave(@PathVariable String id, @PathVariable String customerId) {
        return setup.removeMember(id, customerId, c -> loans.hasRunningLoan(id, c));
    }

    @PostMapping("/groups/{id}/authorise")
    public BorrowerGroup authoriseGroup(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return setup.authoriseGroup(id, u(user));
    }

    @PostMapping("/groups/{id}/reject")
    public BorrowerGroup rejectGroup(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return setup.rejectGroup(id, u(user));
    }

    // group loans
    @PostMapping("/group-loans/assess")
    public GroupLoanService.LoanAssessment assess(@Valid @RequestBody GroupLoanRequest r) { return loans.assess(r); }

    @PostMapping("/group-loans") @ResponseStatus(HttpStatus.CREATED)
    public GroupLoan inputLoan(@Valid @RequestBody GroupLoanRequest r, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return loans.input(r, u(user));
    }

    @GetMapping("/group-loans")
    public List<GroupLoan> groupLoans(@RequestParam(required = false) String groupId) { return loans.list(groupId); }

    @GetMapping("/group-loans/{id}")
    public GroupLoan groupLoan(@PathVariable String id) { return loans.get(id); }

    @PostMapping("/group-loans/{id}/authorise")
    public GroupLoan authoriseLoan(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return loans.authorise(id, u(user));
    }

    @PostMapping("/group-loans/{id}/reject")
    public GroupLoan rejectLoan(@PathVariable String id, @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return loans.reject(id, u(user));
    }

    /** Everything in microfinance waiting for a second user. */
    @GetMapping("/pending")
    public Map<String, Object> pending() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("centres", setup.centres(null).stream().filter(c -> c.getRecordStatus() == RecordStatus.UNAUTHORISED).toList());
        out.put("groups", setup.groups(null).stream().filter(g -> g.getRecordStatus() == RecordStatus.UNAUTHORISED).toList());
        out.put("groupLoans", loans.list(null).stream().filter(l -> l.getRecordStatus() == RecordStatus.UNAUTHORISED).toList());
        out.put("meetings", collections.meetings(null).stream().filter(m -> m.getRecordStatus() == RecordStatus.UNAUTHORISED).toList());
        return out;
    }

    @GetMapping("/portfolio")
    public CollectionService.Portfolio portfolio(@RequestParam(required = false) String officeId) {
        return collections.portfolio(officeId);
    }
}
