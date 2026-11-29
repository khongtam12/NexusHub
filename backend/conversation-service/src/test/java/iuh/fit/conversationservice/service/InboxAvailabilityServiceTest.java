package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.InboxAvailabilityResponse;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InboxAvailabilityServiceTest {

    private static final Instant SATURDAY_NIGHT = Instant.parse("2026-11-28T15:00:00Z");
    private static final Instant MONDAY_MORNING = Instant.parse("2026-11-30T03:00:00Z");

    private final TeamInboxChannelMappingRepository mappingRepository = mock(TeamInboxChannelMappingRepository.class);
    private final TeamInboxRepository teamInboxRepository = mock(TeamInboxRepository.class);

    private InboxAvailabilityService serviceAt(Instant now) {
        return new InboxAvailabilityService(mappingRepository, teamInboxRepository, new OfficeHoursEvaluator(),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private TeamInbox inbox(String id, boolean officeHours, String message) {
        TeamInbox inbox = new TeamInbox(id);
        inbox.setOfficeHoursEnabled(officeHours);
        inbox.setWorkingDays("MON,TUE,WED,THU,FRI");
        inbox.setStartTime("08:00");
        inbox.setEndTime("17:00");
        inbox.setTimezone("Asia/Ho_Chi_Minh");
        inbox.setOutOfOfficeMessage(message);
        return inbox;
    }

    private void mapChannel(TeamInbox inbox) {
        TeamInboxChannelMapping mapping = new TeamInboxChannelMapping();
        mapping.setInbox(inbox);
        when(mappingRepository.findByChannelId("ch-1")).thenReturn(Optional.of(mapping));
    }

    @Test
    void reportsOutsideOfficeHoursWithConfiguredMessage() {
        mapChannel(inbox("inbox-1", true, "Chúng tôi nghỉ cuối tuần."));

        InboxAvailabilityResponse response = serviceAt(SATURDAY_NIGHT).forChannel("t-1", "ch-1");

        assertThat(response.isOutsideOfficeHours()).isTrue();
        assertThat(response.getMessage()).isEqualTo("Chúng tôi nghỉ cuối tuần.");
    }

    @Test
    void reportsAvailableDuringOfficeHours() {
        mapChannel(inbox("inbox-1", true, "x"));

        InboxAvailabilityResponse response = serviceAt(MONDAY_MORNING).forChannel("t-1", "ch-1");

        assertThat(response.isOutsideOfficeHours()).isFalse();
        assertThat(response.getMessage()).isNull();
    }

    @Test
    void inboxWithoutOfficeHoursIsAlwaysAvailable() {
        mapChannel(inbox("inbox-1", false, null));

        assertThat(serviceAt(SATURDAY_NIGHT).forChannel("t-1", "ch-1").isOutsideOfficeHours()).isFalse();
    }

    @Test
    void fallsBackToDefaultInboxAndDefaultMessage() {
        when(mappingRepository.findByChannelId("ch-1")).thenReturn(Optional.empty());
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue("t-1"))
                .thenReturn(Optional.of(inbox("default", true, " ")));

        InboxAvailabilityResponse response = serviceAt(SATURDAY_NIGHT).forChannel("t-1", "ch-1");

        assertThat(response.isOutsideOfficeHours()).isTrue();
        assertThat(response.getMessage()).isEqualTo(ChatAwayMessageService.DEFAULT_MESSAGE);
    }

    @Test
    void noInboxMeansAvailable() {
        when(mappingRepository.findByChannelId("ch-1")).thenReturn(Optional.empty());
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue("t-1")).thenReturn(Optional.empty());

        assertThat(serviceAt(SATURDAY_NIGHT).forChannel("t-1", "ch-1").isOutsideOfficeHours()).isFalse();
    }
}
