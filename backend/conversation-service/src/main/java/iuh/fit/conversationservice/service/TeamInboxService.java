package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.TeamInboxMemberResponse;
import iuh.fit.conversationservice.dto.response.TeammateClientResponse;
import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.mapper.TenantInboxMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TeamInboxService {
    private final TeamInboxRepository teamInboxRepository;
    private final TenantInboxMapper tenantInboxMapper;
    private final TeamInboxMemberRepository teamInboxMemberRepository;
    private final TeamInboxChannelMappingRepository mappingRepository;
    private final MembershipClient membershipClient;
    private final ConversationOutboxRepository conversationOutboxRepository;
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

        Map<String, Object> data = new HashMap<>();
        data.put("eventName", "inbox.mapped");
        data.put("inboxId", inboxId);
        data.put("channelId", channelId);
        data.put("tenantId", tenantId);

        Map<String, Object> event = new HashMap<>();
        event.put("type", "inbox.updated");
        event.put("scope", "inbox");
        event.put("scopeId", inboxId);
        event.put("workspaceId", tenantId);
        event.put("timestamp", Instant.now().toString());
        event.put("data", data);

        ConversationOutboxEvent outboxEvent = ConversationOutboxEvent.builder()
                .tenantId(tenantId)
                .aggregateType("inbox")
                .aggregateId(inboxId)
                .workspaceId(tenantId)
                .eventType("inbox.updated")
                .exchange("redis")
                .routingKey("conversation:realtime-topic")
                .payload(toJson(event))
                .status(ConversationOutboxStatus.PENDING)
                .attempts(0)
                .maxAttempts(5)
                .createdAt(LocalDateTime.now())
                .nextRetryAt(LocalDateTime.now())
                .build();

        conversationOutboxRepository.save(outboxEvent);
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
    @Transactional(readOnly = true)
    public List<TeamInboxMemberResponse> getMembersByInboxId(String inboxId, String memberId) {
        List<TeamInboxMember> members = teamInboxMemberRepository.findByInboxId(inboxId);

        if (memberId != null && !memberId.isBlank()) {
            Optional<TeamInboxMember> requester = teamInboxMemberRepository.findByInboxIdAndMemberId(inboxId, memberId);
            log.info("Member {} requested members for inbox {}, roleInInbox={}",
                    memberId, inboxId, requester.map(r -> r.getRoleInInbox().name()).orElse("NONE"));
        }

        String tenantId = members.stream()
                .map(TeamInboxMember::getTenantId)
                .filter(t -> t != null && !t.isBlank())
                .findFirst()
                .orElse(null);

        Map<String, TeammateClientResponse> teammateMap = fetchTeammatesMap(tenantId);

        return members.stream()
                .map(m -> {
                    TeammateClientResponse teammate = teammateMap.get(m.getMemberId());
                    return TeamInboxMemberResponse.builder()
                            .memberId(m.getMemberId())
                            .roleInInbox(m.getRoleInInbox() != null ? m.getRoleInInbox().name() : "AGENT")
                            .isPrimary(m.isPrimary())
                            .name(teammate != null ? teammate.getName() : null)
                            .email(teammate != null ? teammate.getEmail() : null)
                            .avatarUrl(teammate != null ? teammate.getAvatarUrl() : null)
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<TeamInboxMemberResponse> getMembersByTenantAndAgentId(String tenantId, String agentId) {
        List<TeamInboxMember> memberList = teamInboxMemberRepository.findByTenantIdAndMemberId(tenantId, agentId);
        List<TeamInboxMember> resultMembers = new ArrayList<>();

        if (!memberList.isEmpty()) {
            Optional<TeamInboxMember> managerRecord = memberList.stream()
                    .filter(m -> m.getRoleInInbox() == InboxRole.MANAGER && m.getInbox() != null)
                    .findFirst();

            if (managerRecord.isPresent()) {
                resultMembers = teamInboxMemberRepository.findByInboxId(managerRecord.get().getInbox().getId());
            } else {
                resultMembers = teamInboxMemberRepository.findByTenantId(tenantId);
            }
        } else {
            resultMembers = teamInboxMemberRepository.findByTenantId(tenantId);
        }

        Map<String, TeammateClientResponse> teammateMap = fetchTeammatesMap(tenantId);

        return resultMembers.stream()
                .map(m -> {
                    TeammateClientResponse teammate = teammateMap.get(m.getMemberId());
                    return TeamInboxMemberResponse.builder()
                            .memberId(m.getMemberId())
                            .roleInInbox(m.getRoleInInbox() != null ? m.getRoleInInbox().name() : "AGENT")
                            .isPrimary(m.isPrimary())
                            .name(teammate != null ? teammate.getName() : null)
                            .email(teammate != null ? teammate.getEmail() : null)
                            .avatarUrl(teammate != null ? teammate.getAvatarUrl() : null)
                            .build();
                })
                .collect(Collectors.toList());
    }

    private Map<String, TeammateClientResponse> fetchTeammatesMap(String tenantId) {
        Map<String, TeammateClientResponse> teammateMap = new HashMap<>();
        if (tenantId != null && !tenantId.isBlank()) {
            try {
                List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId);
                if (teammates != null) {
                    for (TeammateClientResponse t : teammates) {
                        if (t.getAgentId() != null) teammateMap.put(t.getAgentId(), t);
                        if (t.getUserId() != null) teammateMap.put(t.getUserId(), t);
                        if (t.getId() != null) teammateMap.put(t.getId(), t);
                    }
                }
            } catch (Exception e) {
                log.warn("Could not fetch teammate details from membership-service for tenantId={}: {}", tenantId, e.getMessage());
            }
        }
        return teammateMap;
    }
    private String toJson(Map<String, Object> event) {
        try {
            return new ObjectMapper().writeValueAsString(event);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize realtime event", e);
        }
    }
}
