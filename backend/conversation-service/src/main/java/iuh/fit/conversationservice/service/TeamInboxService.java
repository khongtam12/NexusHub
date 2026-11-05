package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.request.UpdateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.*;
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
import java.util.*;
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
    private final OfficeHoursEvaluator officeHoursEvaluator;

    @Transactional
    public void mapChannelToInbox(String tenantId, String inboxId, String channelId) {
        if (inboxId == null || inboxId.isBlank() || channelId == null || channelId.isBlank())
            return;

        TeamInbox teamInbox = teamInboxRepository.findById(inboxId)
                .orElseThrow(() -> new IllegalArgumentException("Team Inbox không tồn tại với ID: " + inboxId));

        Optional<TeamInboxChannelMapping> existingOpt = mappingRepository.findByChannelId(channelId);
        if (existingOpt.isPresent()) {
            TeamInboxChannelMapping existing = existingOpt.get();
            // Channel đã được map vào đúng inbox này → không cần làm gì thêm
            if (existing.getInbox().getId().equals(inboxId)) {
                return;
            }
            // Channel đang map sang inbox khác → xóa cũ, flush ngay để tránh
            // Hibernate INSERT-before-DELETE gây duplicate key constraint
            mappingRepository.delete(existing);
            mappingRepository.flush();
        }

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
                .officeHoursEnabled(Boolean.TRUE.equals(teamInbox.getOfficeHoursEnabled()))
                .workingDays(teamInbox.getWorkingDays())
                .startTime(teamInbox.getStartTime())
                .endTime(teamInbox.getEndTime())
                .timezone(teamInbox.getTimezone())
                .outOfOfficeMessage(teamInbox.getOutOfOfficeMessage())
                .replyTimeEnabled(Boolean.TRUE.equals(teamInbox.getReplyTimeEnabled()))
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
        List<TeamInbox> list = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);
        return list.stream().map(inbox -> tenantInboxMapper.toTenantInboxResponse(inbox)).toList();

    }

    public List<TenantInboxResponse> getAllInboxesByMemberId(String memberId) {
        List<TenantInboxResponse> list = teamInboxRepository.findByMemberIdAndIsArchivedFalse(memberId);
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
                List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId, null);
                if (teammates != null) {
                    for (TeammateClientResponse t : teammates) {
                        if (t.getAgentId() != null)
                            teammateMap.put(t.getAgentId(), t);
                        if (t.getUserId() != null)
                            teammateMap.put(t.getUserId(), t);
                        if (t.getId() != null)
                            teammateMap.put(t.getId(), t);
                    }
                }
            } catch (Exception e) {
                log.warn("Could not fetch teammate details from membership-service for tenantId={}: {}", tenantId,
                        e.getMessage());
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

    @Transactional(readOnly = true)
    public TeamInboxDetailResponse getInboxById(String inboxId) {
        TeamInbox inbox = teamInboxRepository.findById(inboxId)
                .orElseThrow(() -> new IllegalArgumentException("Team Inbox không tồn tại với ID: " + inboxId));

        return mapToDetailResponse(inbox);
    }

    @Transactional
    public TeamInboxDetailResponse updateInbox(String inboxId, String tenantId, UpdateTeamInboxRequest req) {
        TeamInbox inbox = teamInboxRepository.findById(inboxId)
                .filter(found -> tenantId != null && tenantId.equals(found.getTenantId()))
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST));

        if (req.getAssignmentMethod() != null) {
            inbox.setAssignmentMethod(req.getAssignmentMethod());
        }
        if (req.getSelfAssignOnReply() != null) {
            inbox.setSelfAssignOnReply(req.getSelfAssignOnReply());
        }
        if (req.getPresenceEnabled() != null) {
            inbox.setPresenceEnabled(req.getPresenceEnabled());
        }
        if (req.getIgnoreAwayStatus() != null) {
            inbox.setIgnoreAwayStatus(req.getIgnoreAwayStatus());
        }
        if (req.getMaxAssignmentLimit() != null) {
            inbox.setMaxAssignmentLimit(req.getMaxAssignmentLimit());
        }
        if (req.getName() != null) {
            inbox.setName(req.getName());
        }
        if (req.getDescription() != null) {
            inbox.setDescription(req.getDescription());
        }

        if (Boolean.TRUE.equals(req.getIsDefault())) {
            teamInboxRepository.findByTenantIdAndIsDefaultTrue(inbox.getTenantId())
                    .ifPresent(old -> {
                        old.setDefault(false);
                        teamInboxRepository.save(old);
                    });
            inbox.setDefault(true);
        } else if (Boolean.FALSE.equals(req.getIsDefault())) {
            inbox.setDefault(false);
        }

        applyOfficeHours(inbox, req);

        TeamInbox saved = teamInboxRepository.save(inbox);
        return mapToDetailResponse(saved);
    }

    private void applyOfficeHours(TeamInbox inbox, UpdateTeamInboxRequest req) {
        boolean touched = req.getOfficeHoursEnabled() != null || req.getWorkingDays() != null
                || req.getStartTime() != null || req.getEndTime() != null || req.getTimezone() != null;
        if (!touched) {
            return;
        }

        boolean enabled = req.getOfficeHoursEnabled() != null ? req.getOfficeHoursEnabled() : inbox.isOfficeHoursEnabled();
        String workingDays = req.getWorkingDays() != null ? req.getWorkingDays() : inbox.getWorkingDays();
        String startTime = req.getStartTime() != null ? req.getStartTime() : inbox.getStartTime();
        String endTime = req.getEndTime() != null ? req.getEndTime() : inbox.getEndTime();
        String timezone = req.getTimezone() != null ? req.getTimezone() : inbox.getTimezone();

        if (enabled && !officeHoursEvaluator.isValidSchedule(workingDays, startTime, endTime, timezone)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        inbox.setOfficeHoursEnabled(enabled);
        inbox.setWorkingDays(workingDays);
        inbox.setStartTime(startTime);
        inbox.setEndTime(endTime);
        inbox.setTimezone(timezone);
    }

    @Transactional(readOnly = true)
    public List<TeamInboxDetailResponse> getDetailedInboxesByTenantId(String tenantId) {
        List<TeamInbox> list = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);
        return list.stream()
                .map(this::mapToDetailResponse)
                .collect(Collectors.toList());
    }


    @Transactional(readOnly = true)
    public PaginatedTeammateWorkload getTeammateWorkloadsPaged(
            String tenantId, String query, String inboxId, int page, int size) {

        List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId, query);
        if (teammates == null)
            teammates = new ArrayList<>();

        // 2. Nếu có lọc theo inboxId, chỉ giữ lại các thành viên thuộc inbox đó
        if (inboxId != null && !inboxId.isBlank() && !"all".equalsIgnoreCase(inboxId)) {
            List<TeamInboxMember> inboxMembers = teamInboxMemberRepository.findByInboxId(inboxId);
            Set<String> memberIdsInInbox = inboxMembers.stream()
                    .map(TeamInboxMember::getMemberId)
                    .collect(Collectors.toSet());

            teammates = teammates.stream()
                    .filter(t -> {
                        String id = t.getAgentId() != null ? t.getAgentId()
                                : (t.getUserId() != null ? t.getUserId() : t.getId());
                        return id != null && memberIdsInInbox.contains(id);
                    })
                    .collect(Collectors.toList());
        }

        int totalElements = teammates.size();
        int totalPages = (int) Math.ceil((double) totalElements / size);

        int start = Math.min(page * size, totalElements);
        int end = Math.min(start + size, totalElements);
        List<TeammateClientResponse> pagedTeammates = teammates.subList(start, end);

        List<TeamInbox> allInboxes = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);

        List<TeammateWorkloadResponse> content = pagedTeammates.stream().map(t -> {
            String agentId = t.getAgentId() != null ? t.getAgentId()
                    : (t.getUserId() != null ? t.getUserId() : t.getId());

            List<TeamInboxMember> memberRecords = teamInboxMemberRepository.findByTenantIdAndMemberId(tenantId,
                    agentId);

            List<TeammateInboxLimit> limits = memberRecords.stream()
                    .filter(m -> m.getInbox() != null)
                    .map(m -> TeammateInboxLimit.builder()
                            .id(m.getInbox().getId())
                            .name(m.getInbox().getName())
                            .isPrimary(m.isPrimary())
                            .maxAssignmentLimit(
                                    m.getInbox().getMaxAssignmentLimit() != null ? m.getInbox().getMaxAssignmentLimit()
                                            : 0)
                            .build())
                    .collect(Collectors.toList());

            return TeammateWorkloadResponse.builder()
                    .teammateId(agentId)
                    .name(t.getName())
                    .email(t.getEmail())
                    .avatarUrl(t.getAvatarUrl())
                    .inboxes(limits)
                    .build();
        }).collect(Collectors.toList());

        return PaginatedTeammateWorkload.builder()
                .content(content)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .page(page)
                .size(size)
                .build();
    }

    private TeamInboxDetailResponse mapToDetailResponse(TeamInbox inbox) {
        List<TeamInboxMemberResponse> memberResponses = getMembersByInboxId(inbox.getId(), null);

        return TeamInboxDetailResponse.builder()
                .id(inbox.getId())
                .name(inbox.getName())
                .description(inbox.getDescription())
                .assignmentMethod(inbox.getAssignmentMethod() != null ? inbox.getAssignmentMethod().name() : "MANUAL")
                .selfAssignOnReply(inbox.getSelfAssignOnReply() != null ? inbox.getSelfAssignOnReply() : false)
                .presenceEnabled(inbox.getPresenceEnabled() != null ? inbox.getPresenceEnabled() : true)
                .ignoreAwayStatus(inbox.isIgnoreAwayStatus())
                .maxAssignmentLimit(inbox.getMaxAssignmentLimit())
                .isDefault(inbox.isDefault())
                .officeHoursEnabled(inbox.isOfficeHoursEnabled())
                .workingDays(inbox.getWorkingDays())
                .startTime(inbox.getStartTime())
                .endTime(inbox.getEndTime())
                .timezone(inbox.getTimezone())
                .members(memberResponses)
                .build();
    }

}
