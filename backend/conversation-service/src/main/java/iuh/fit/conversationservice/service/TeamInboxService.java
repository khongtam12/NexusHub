package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TeamInboxService {
    private final TeamInboxRepository teamInboxRepository;

    @Transactional
    public TeamInbox save(CreateTeamInboxRequest teamInbox) {



        TeamInbox team = TeamInbox.builder()
                .assignmentMethod(teamInbox.getAssignmentMethod() != null ? teamInbox.getAssignmentMethod()
                        : AssignmentMethod.MANUAL)
                .createdAt(LocalDateTime.now())
                .channelMappings(new ArrayList<>())
                .description(teamInbox.getDescription())
                .name(teamInbox.getName())
                .createdBy(teamInbox.getUserId())
                .ignoreAwayStatus(teamInbox.isIgnoreAwayStatus())
                .isDefault(teamInbox.isDefault())
                .updatedAt(LocalDateTime.now())
                .maxAssignmentLimit(teamInbox.getMaxAssignmentLimit())
                .officeHoursEnabled(teamInbox.isOfficeHoursEnabled())
                .workingDays(teamInbox.getWorkingDays())
                .startTime(teamInbox.getStartTime())
                .endTime(teamInbox.getEndTime())
                .timezone(teamInbox.getTimezone())
                .outOfOfficeMessage(teamInbox.getOutOfOfficeMessage())
                .replyTimeEnabled(teamInbox.isReplyTimeEnabled())
                .expectedReplyTime(teamInbox.getExpectedReplyTime())
                .tenantId(teamInbox.getTenantId())
                .members(new ArrayList<>())
                .isArchived(false)
                .build();
        int order = 1;
        TeamInboxMember creatorMember = TeamInboxMember.builder()
                .tenantId(teamInbox.getTenantId())
                .inbox(team)
                .memberId(teamInbox.getUserId())
                .isPrimary(true)
                .roleInInbox(InboxRole.MANAGER)
                .roundRobinOrder(order++)
                .build();
        team.getMembers().add(creatorMember);

        if (teamInbox.getMemberIds() != null && !teamInbox.getMemberIds().isEmpty()) {
            for (String memberId : teamInbox.getMemberIds()) {
                // Tránh thêm trùng người tạo nếu người tạo đã nằm trong mảng memberIds
                if (memberId.equals(teamInbox.getUserId())) {
                    continue;
                }
                TeamInboxMember member = TeamInboxMember.builder()
                        .tenantId(teamInbox.getTenantId())
                        .memberId(memberId)
                        .inbox(team)
                        .isPrimary(true)
                        .roleInInbox(InboxRole.AGENT)
                        .roundRobinOrder(order++)
                        .build();
                team.getMembers().add(member);
            }
        }
        if (teamInbox.getSecondaryMemberIds() != null && !teamInbox.getSecondaryMemberIds().isEmpty()) {
            for (String memberId : teamInbox.getSecondaryMemberIds()) {
                if (memberId.equals(teamInbox.getUserId())) {
                    continue;
                }
                TeamInboxMember member = TeamInboxMember.builder()
                        .tenantId(teamInbox.getTenantId())
                        .memberId(memberId)
                        .inbox(team)
                        .isPrimary(false)
                        .roleInInbox(InboxRole.AGENT)
                        .roundRobinOrder(order++)
                        .build();
                team.getMembers().add(member);
            }
        }


        if (teamInbox.getChannelIds() != null && !teamInbox.getChannelIds().isEmpty()) {
            for (String channelId : teamInbox.getChannelIds()) {
                TeamInboxChannelMapping mapping = TeamInboxChannelMapping.builder()
                        .tenantId(teamInbox.getTenantId())
                        .channelId(channelId)
                        .inbox(team)
                        .build();
                team.getChannelMappings().add(mapping);
            }
        }
        return teamInboxRepository.save(team);
    }

    public List<TeamInbox> getInboxesByTenantId(String tenantId) {
        return teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);
    }
}
