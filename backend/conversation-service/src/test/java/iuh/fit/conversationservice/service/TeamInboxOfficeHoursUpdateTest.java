package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.request.UpdateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.TeamInboxDetailResponse;
import iuh.fit.conversationservice.dto.response.TeamInboxMemberResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxMember;
import iuh.fit.conversationservice.model.InboxRole;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TeamInboxOfficeHoursUpdateTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String INBOX_ID = "inbox-1";

    @Mock
    private TeamInboxRepository teamInboxRepository;
    @Mock
    private TeamInboxMemberRepository teamInboxMemberRepository;
    @Mock
    private PlanEntitlementGuard planEntitlementGuard;
    @Mock
    private MembershipClient membershipClient;
    @Spy
    private OfficeHoursEvaluator officeHoursEvaluator = new OfficeHoursEvaluator();

    @InjectMocks
    private TeamInboxService teamInboxService;

    private TeamInbox inbox;

    @BeforeEach
    void setUp() {
        inbox = TeamInbox.builder().id(INBOX_ID).tenantId(TENANT_ID).name("Support").build();
        when(teamInboxRepository.findById(INBOX_ID)).thenReturn(Optional.of(inbox));
        when(teamInboxRepository.save(any(TeamInbox.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private UpdateTeamInboxRequest.UpdateTeamInboxRequestBuilder validSchedule() {
        return UpdateTeamInboxRequest.builder()
                .officeHoursEnabled(true)
                .workingDays("MON,TUE")
                .startTime("08:00 AM")
                .endTime("05:30 PM")
                .timezone("Asia/Tokyo");
    }

    private void assertRejected(UpdateTeamInboxRequest request) {
        assertThatThrownBy(() -> teamInboxService.updateInbox(INBOX_ID, TENANT_ID, request))
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
        verify(teamInboxRepository, never()).save(any());
    }

    @Test
    void exposesStableRotationPositionsAndDoesNotNumberManagers() {
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 9, 0);
        when(teamInboxMemberRepository.findByInboxId(INBOX_ID)).thenReturn(List.of(
                rotationMember("agent-b", InboxRole.AGENT, 0, first),
                rotationMember("agent-later", InboxRole.AGENT, 0, first.plusDays(1)),
                rotationMember("manager", InboxRole.MANAGER, 0, first.minusDays(1)),
                rotationMember("agent-a", InboxRole.AGENT, 0, first),
                rotationMember("agent-last", InboxRole.AGENT, 1, first.minusDays(1))));

        assertThat(teamInboxService.getMembersByInboxId(INBOX_ID, null))
                .extracting(TeamInboxMemberResponse::getMemberId, TeamInboxMemberResponse::getRoundRobinPosition)
                .containsExactly(tuple("manager", null), tuple("agent-a", 1), tuple("agent-b", 2),
                        tuple("agent-later", 3), tuple("agent-last", 4));
    }

    private TeamInboxMember rotationMember(String id, InboxRole role, int order, LocalDateTime createdAt) {
        return TeamInboxMember.builder().memberId(id).tenantId(TENANT_ID).inbox(inbox)
                .roleInInbox(role).roundRobinOrder(order).createdAt(createdAt).build();
    }

    @Test
    void savesOfficeHours() {
        TeamInboxDetailResponse response = teamInboxService.updateInbox(INBOX_ID, TENANT_ID, validSchedule().build());

        assertThat(response.isOfficeHoursEnabled()).isTrue();
        assertThat(response.getWorkingDays()).isEqualTo("MON,TUE");
        assertThat(response.getStartTime()).isEqualTo("08:00 AM");
        assertThat(response.getEndTime()).isEqualTo("05:30 PM");
        assertThat(response.getTimezone()).isEqualTo("Asia/Tokyo");
    }

    @Test
    void disablingKeepsTheSchedule() {
        teamInboxService.updateInbox(INBOX_ID, TENANT_ID, validSchedule().build());

        teamInboxService.updateInbox(INBOX_ID, TENANT_ID,
                UpdateTeamInboxRequest.builder().officeHoursEnabled(false).build());

        assertThat(inbox.isOfficeHoursEnabled()).isFalse();
        assertThat(inbox.getWorkingDays()).isEqualTo("MON,TUE");
    }

    @Test
    void disablingAllowsAnIncompleteSchedule() {
        teamInboxService.updateInbox(INBOX_ID, TENANT_ID,
                UpdateTeamInboxRequest.builder().officeHoursEnabled(false).workingDays("").build());

        assertThat(inbox.isOfficeHoursEnabled()).isFalse();
    }

    @Test
    void enablingWithoutDaysIsRejected() {
        assertRejected(validSchedule().workingDays("").build());
    }

    @Test
    void equalTimesAreRejected() {
        assertRejected(validSchedule().endTime("08:00 AM").build());
    }

    @Test
    void invalidTimezoneIsRejected() {
        assertRejected(validSchedule().timezone("Mars/Base").build());
    }

    @Test
    void enablingAnInboxWithoutScheduleIsRejected() {
        assertRejected(UpdateTeamInboxRequest.builder().officeHoursEnabled(true).build());
    }

    @Test
    void inboxOfAnotherTenantIsRejected() {
        assertThatThrownBy(() -> teamInboxService.updateInbox(INBOX_ID, "other-tenant", validSchedule().build()))
                .isInstanceOf(AppException.class);
        verify(teamInboxRepository, never()).save(any());
        assertThat(inbox.isOfficeHoursEnabled()).isFalse();
    }

    @Test
    void missingInboxFailsLikeAnotherTenant() {
        when(teamInboxRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamInboxService.updateInbox("missing", TENANT_ID, validSchedule().build()))
                .isInstanceOf(AppException.class);
    }

    @Test
    void assignmentUpdateIgnoresABrokenExistingSchedule() {
        inbox.setOfficeHoursEnabled(true);
        inbox.setWorkingDays("");

        teamInboxService.updateInbox(INBOX_ID, TENANT_ID,
                UpdateTeamInboxRequest.builder().maxAssignmentLimit(7).build());

        assertThat(inbox.getMaxAssignmentLimit()).isEqualTo(7);
        verify(teamInboxRepository).save(inbox);
    }

    @Test
    void savesAwayMessageSettings() {
        TeamInboxDetailResponse response = teamInboxService.updateInbox(INBOX_ID, TENANT_ID,
                validSchedule().awayMessageEnabled(true).outOfOfficeMessage("  Chúng tôi sẽ trả lời lúc 8h.  ").build());

        assertThat(response.isAwayMessageEnabled()).isTrue();
        assertThat(response.getOutOfOfficeMessage()).isEqualTo("Chúng tôi sẽ trả lời lúc 8h.");
    }

    @Test
    void blankAwayMessageFallsBackToDefault() {
        inbox.setOutOfOfficeMessage("old");

        teamInboxService.updateInbox(INBOX_ID, TENANT_ID, UpdateTeamInboxRequest.builder().outOfOfficeMessage(" ").build());

        assertThat(inbox.getOutOfOfficeMessage()).isNull();
    }

    @Test
    void tooLongAwayMessageIsRejected() {
        assertRejected(UpdateTeamInboxRequest.builder().outOfOfficeMessage("x".repeat(1001)).build());
    }

    @Test
    void enablingAwayMessageRequiresOfficeHoursFeature() {
        teamInboxService.updateInbox(INBOX_ID, TENANT_ID, UpdateTeamInboxRequest.builder().awayMessageEnabled(true).build());

        verify(planEntitlementGuard).requireFeature(TENANT_ID, "OFFICE_HOURS");
    }
}
