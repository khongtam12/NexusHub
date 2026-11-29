package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.InboxAvailabilityResponse;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InboxAvailabilityService {

    private final TeamInboxChannelMappingRepository mappingRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final OfficeHoursEvaluator officeHoursEvaluator;
    private final Clock clock;

    @Transactional(readOnly = true)
    public InboxAvailabilityResponse forChannel(String tenantId, String channelId) {
        TeamInbox inbox = resolveInbox(tenantId, channelId).orElse(null);
        boolean outside = inbox != null && officeHoursEvaluator.isOutsideOfficeHours(inbox, clock.instant());
        return InboxAvailabilityResponse.builder()
                .outsideOfficeHours(outside)
                .message(outside ? messageOf(inbox) : null)
                .build();
    }

    private Optional<TeamInbox> resolveInbox(String tenantId, String channelId) {
        Optional<TeamInbox> mapped = channelId == null || channelId.isBlank()
                ? Optional.empty()
                : mappingRepository.findByChannelId(channelId)
                        .map(TeamInboxChannelMapping::getInbox)
                        .filter(inbox -> inbox != null && !inbox.isArchived());
        if (mapped.isPresent()) {
            return mapped;
        }
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId).filter(inbox -> !inbox.isArchived());
    }

    private String messageOf(TeamInbox inbox) {
        String message = inbox.getOutOfOfficeMessage();
        return message == null || message.isBlank() ? ChatAwayMessageService.DEFAULT_MESSAGE : message;
    }
}
