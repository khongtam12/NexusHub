package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.mapper.TenantInboxMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TeamInboxService {
    private final TeamInboxRepository teamInboxRepository;
    private final TenantInboxMapper tenantInboxMapper;
    private final TeamInboxMemberRepository teamInboxMemberRepository;
    private final TeamInboxChannelMappingRepository mappingRepository;

    @Transactional
    public void mapChannelToInbox(String tenantId, String inboxId, String channelId) {
        if (inboxId == null || inboxId.isBlank() || channelId == null || channelId.isBlank()) return;

        TeamInbox teamInbox = teamInboxRepository.findById(inboxId)
                .orElseThrow(() -> new IllegalArgumentException("Team Inbox không tồn tại với ID: " + inboxId));

        mappingRepository.findByChannelId(channelId).ifPresent(mappingRepository::delete);

        TeamInboxChannelMapping mapping = TeamInboxChannelMapping.builder()
                .tenantId(tenantId)
                .channelId(channelId)
                .inbox(teamInbox)
                .build();

        mappingRepository.save(mapping);
        log.info("Mapped channelId={} to inboxId={} for tenantId={}", channelId, inboxId, tenantId);
    }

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

    public List<TenantInboxResponse> getInboxesByTenantId(String tenantId) {
       List<TeamInbox> list= teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);
       return list.stream().map(inbox-> tenantInboxMapper.toTenantInboxResponse(inbox)).toList();



    }
    public List<TenantInboxResponse> getAllInboxesByMemberId(String memberId) {
        List<TenantInboxResponse> list= teamInboxRepository.findByMemberIdAndIsArchivedFalse(memberId);
        return list;

    }
    public void createTeamInboxMember(AssignMemberInboxesRequest teamInbox) {
        if (teamInbox.getPrimaryInbox() != null && !teamInbox.getPrimaryInbox().isBlank()) {
            TeamInboxMember memberPri = TeamInboxMember.builder()
                    .memberId(teamInbox.getAgentId())
                    .inbox(TeamInbox.builder().id(teamInbox.getPrimaryInbox()).build())
                    .roleInInbox(InboxRole.AGENT)
                    .roundRobinOrder(0)
                    .isPrimary(true)
                    .tenantId(teamInbox.getTenantId())
                    .build();
            teamInboxMemberRepository.save(memberPri);
        }

        if (teamInbox.getSecondaryInbox() != null && !teamInbox.getSecondaryInbox().isBlank()) {
            TeamInboxMember memberSec = TeamInboxMember.builder()
                    .memberId(teamInbox.getAgentId())
                    .inbox(TeamInbox.builder().id(teamInbox.getSecondaryInbox()).build())
                    .roleInInbox(InboxRole.AGENT)
                    .roundRobinOrder(0)
                    .isPrimary(false)
                    .tenantId(teamInbox.getTenantId())
                    .build();
            teamInboxMemberRepository.save(memberSec);
        }
    }
}
