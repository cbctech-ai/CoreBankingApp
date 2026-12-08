package com.corebank.mfi;

import com.corebank.arrangement.ScheduleCalculator.Frequency;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class MfiRequests {
    private MfiRequests() {}

    public record OrgUnitRequest(@NotBlank String id, @NotBlank String name, @NotNull OrgUnit.Level level, String parentId) {}

    /** firstMeetingDate sets the meeting weekday; it defaults to the next occurrence of meetingDay. */
    public record CentreRequest(@NotBlank String name, @NotBlank String branchId, String village, String fieldOfficer,
                                java.time.DayOfWeek meetingDay, Frequency meetingFrequency, LocalDate firstMeetingDate) {}

    /** Household assessment of a member, normally from the loan application and the credit bureau report. */
    public record MemberRequest(@NotBlank String customerId, GroupMember.Role role, BigDecimal annualHouseholdIncome,
                                BigDecimal monthlyExternalObligations, BigDecimal externalOutstanding, Integer otherLenders) {}

    public record GroupRequest(@NotBlank String name, @NotBlank String centreId, @NotNull BorrowerGroup.GroupType type,
                               List<@Valid MemberRequest> members) {}

    public record ShareRequest(@NotBlank String customerId, @NotNull BigDecimal amount, String settlementAccount, String purpose) {}

    /**
     * A loan cycle for a group. Instalments fall due on the centre's meetings; firstDueDate (a meeting date)
     * defaults to the first meeting at least one period away. instalments defaults to as many as fit in the term.
     */
    public record GroupLoanRequest(@NotBlank String groupId, @NotBlank String productId, @NotNull Integer termMonths,
                                   Integer instalments, LocalDate firstDueDate, BigDecimal rate,
                                   @NotEmpty List<@Valid ShareRequest> shares) {}

    public record EntryRequest(@NotBlank String arrangementId, BigDecimal collected, Boolean attended) {}

    /** Loans left out of entries are recorded as absent with nothing collected. */
    public record MeetingRequest(LocalDate meetingDate, String notes, List<@Valid EntryRequest> entries) {}
}
