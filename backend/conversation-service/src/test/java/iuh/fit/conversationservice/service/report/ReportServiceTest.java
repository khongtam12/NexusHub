package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.response.TeammateClientResponse;
import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportAutomationResponse;
import iuh.fit.conversationservice.dto.response.report.ReportBusyHoursResponse;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import iuh.fit.conversationservice.repository.ReportQueryRepository;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AgentActivity;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AgentFirstResponse;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AutomationCounts;
import iuh.fit.conversationservice.repository.ReportQueryRepository.DailyChannelCount;
import iuh.fit.conversationservice.repository.ReportQueryRepository.HourCount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportServiceTest {

    private ReportQueryRepository repository;
    private MembershipClient membershipClient;
    private ReportService service;
    private final ReportFilter filter = ReportFilter.of("tenant-1", "2026-10-01", "2026-10-03", "UTC",
            null, null, null);

    @BeforeEach
    void setUp() {
        repository = mock(ReportQueryRepository.class);
        membershipClient = mock(MembershipClient.class);
        service = new ReportService(repository, membershipClient);
    }

    private static TeammateClientResponse teammate(String id, String name) {
        TeammateClientResponse teammate = new TeammateClientResponse();
        teammate.setId(id);
        teammate.setName(name);
        return teammate;
    }

    @Test
    void agentsMergeActivityWithFirstResponseAndSkipAutomatedSenders() {
        when(repository.agentActivity(any())).thenReturn(List.of(
                new AgentActivity("member-1", 3, 1, 0),
                new AgentActivity("member-2", 5, 4, 1),
                new AgentActivity("system:auto-reply", 2, 0, 0)));
        when(repository.agentFirstResponse(any())).thenReturn(List.of(
                new AgentFirstResponse("member-1", 120.0, 3),
                new AgentFirstResponse("member-3", 30.0, 1)));
        when(membershipClient.getTeammatesByTenant(eq("tenant-1"), isNull()))
                .thenReturn(List.of(teammate("member-1", "An"), teammate("member-2", "Binh")));

        List<ReportAgentPerformance> rows = service.agents(filter);

        assertThat(rows).extracting(ReportAgentPerformance::getAgentId)
                .containsExactly("member-2", "member-1", "member-3");
        ReportAgentPerformance first = rows.get(1);
        assertThat(first.getName()).isEqualTo("An");
        assertThat(first.getAssigned()).isEqualTo(3);
        assertThat(first.getMedianFirstResponseSeconds()).isEqualTo(120.0);
        assertThat(first.getFirstResponseSampleSize()).isEqualTo(3);
        assertThat(rows.get(2).getName()).isNull();
        assertThat(rows.get(2).getAssigned()).isZero();
    }

    @Test
    void agentsWithoutActivityDoNotCallMembership() {
        when(repository.agentActivity(any())).thenReturn(List.of());
        when(repository.agentFirstResponse(any())).thenReturn(List.of());

        assertThat(service.agents(filter)).isEmpty();
        verify(membershipClient, never()).getTeammatesByTenant(anyString(), any());
    }

    @Test
    void agentPerformanceReturnsZeroRowWhenAgentHasNoActivity() {
        when(repository.agentActivity(any())).thenReturn(List.of());
        when(repository.agentFirstResponse(any())).thenReturn(List.of());
        when(membershipClient.getTeammatesByTenant(eq("tenant-1"), isNull()))
                .thenReturn(List.of(teammate("member-9", "Chi")));

        ReportAgentPerformance row = service.agentPerformance(filter.forAgent("member-9"));

        assertThat(row.getAgentId()).isEqualTo("member-9");
        assertThat(row.getName()).isEqualTo("Chi");
        assertThat(row.getResolved()).isZero();
    }

    @Test
    void volumeFillsEveryDayOfTheRange() {
        LocalDate day1 = LocalDate.of(2026, 10, 1);
        LocalDate day3 = LocalDate.of(2026, 10, 3);
        when(repository.newByDayAndChannel(any())).thenReturn(List.of(
                new DailyChannelCount(day1, "TELEGRAM", 2),
                new DailyChannelCount(day1, "EMAIL", 1),
                new DailyChannelCount(day3, null, 4)));
        when(repository.resolvedByDayAndChannel(any())).thenReturn(List.of(
                new DailyChannelCount(day3, "TELEGRAM", 3)));

        ReportVolumeResponse volume = service.volume(filter);

        assertThat(volume.getDays()).hasSize(3);
        assertThat(volume.getDays().get(0).getNewConversations()).isEqualTo(3);
        assertThat(volume.getDays().get(0).getNewByChannel()).containsEntry("TELEGRAM", 2L);
        assertThat(volume.getDays().get(1).getNewConversations()).isZero();
        assertThat(volume.getDays().get(2).getNewByChannel()).containsEntry("UNKNOWN", 4L);
        assertThat(volume.getDays().get(2).getResolvedConversations()).isEqualTo(3);
    }

    @Test
    void automationRatesAreNullWithoutConversations() {
        when(repository.automation(any())).thenReturn(new AutomationCounts(0, 0, 0));
        when(repository.handoffReasons(any())).thenReturn(Map.of());

        ReportAutomationResponse automation = service.automation(filter);

        assertThat(automation.getHandoffRate()).isNull();
        assertThat(automation.getBotResolutionRate()).isNull();
    }

    @Test
    void automationRatesAreFractionsOfNewConversations() {
        when(repository.automation(any())).thenReturn(new AutomationCounts(4, 1, 2));
        when(repository.handoffReasons(any())).thenReturn(Map.of("LOW_AI_CONFIDENCE", 1L));

        ReportAutomationResponse automation = service.automation(filter);

        assertThat(automation.getHandoffRate()).isEqualTo(0.25);
        assertThat(automation.getBotResolutionRate()).isEqualTo(0.5);
    }

    @Test
    void busyHoursUseMondayAsTheFirstRow() {
        when(repository.busyHours(any())).thenReturn(List.of(
                new HourCount(1, 9, 5),
                new HourCount(7, 23, 2)));

        ReportBusyHoursResponse busyHours = service.busyHours(filter);

        assertThat(busyHours.getNewConversationsByWeekdayAndHour()[0][9]).isEqualTo(5);
        assertThat(busyHours.getNewConversationsByWeekdayAndHour()[6][23]).isEqualTo(2);
    }
}
