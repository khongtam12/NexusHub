package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.request.DeactivateInboxRequest;
import iuh.fit.conversationservice.dto.request.UpdateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.*;
import iuh.fit.conversationservice.mapper.TenantInboxMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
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
    private final ConversationRepository conversationRepository;
    private final MembershipClient membershipClient;
    private final ConversationOutboxRepository conversationOutboxRepository;
    private final OfficeHoursEvaluator officeHoursEvaluator;
    private static final int MAX_AWAY_MESSAGE_LENGTH = 1000;
    private final PlanEntitlementGuard planEntitlementGuard;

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

        validateCreateEntitlements(teamInbox);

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
        Map<String, TeammateClientResponse> teammateMap = fetchTeammatesMap(teamInbox.getTenantId());
        String creatorId = resolveToAgentId(teamInbox.getUserId(), teammateMap);
        if ((creatorId == null || creatorId.isBlank()) && teamInbox.getMemberIds() != null
                && !teamInbox.getMemberIds().isEmpty()) {
            creatorId = resolveToAgentId(teamInbox.getMemberIds().get(0), teammateMap);
        }

        Set<String> processedMemberIds = new HashSet<>();
        if (creatorId != null && !creatorId.isBlank()) {
            processedMemberIds.add(creatorId);
            TeamInboxMember creatorMember = TeamInboxMember.builder()
                    .tenantId(teamInbox.getTenantId())
                    .inbox(team)
                    .memberId(creatorId)
                    .isPrimary(true)
                    .roleInInbox(InboxRole.MANAGER)
                    .roundRobinOrder(order++)
                    .build();
            team.getMembers().add(creatorMember);
        }

        if (teamInbox.getMemberIds() != null && !teamInbox.getMemberIds().isEmpty()) {
            for (String rawMemberId : teamInbox.getMemberIds()) {
                String memberId = resolveToAgentId(rawMemberId, teammateMap);
                if (memberId == null || memberId.isBlank() || processedMemberIds.contains(memberId)) {
                    continue;
                }
                processedMemberIds.add(memberId);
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
            for (String rawMemberId : teamInbox.getSecondaryMemberIds()) {
                String memberId = resolveToAgentId(rawMemberId, teammateMap);
                if (memberId == null || memberId.isBlank() || processedMemberIds.contains(memberId)) {
                    continue;
                }
                processedMemberIds.add(memberId);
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

    @Transactional
    public List<String> syncMemberInboxes(String memberId, String tenantId, List<String> requestedInboxIds) {
        if (memberId == null || memberId.isBlank() || tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        Set<String> desiredIds = requestedInboxIds == null
                ? Set.of()
                : requestedInboxIds.stream()
                        .filter(id -> id != null && !id.isBlank())
                        .collect(Collectors.toCollection(java.util.LinkedHashSet::new));

        Map<String, TeamInbox> validInboxes = new java.util.LinkedHashMap<>();
        if (!desiredIds.isEmpty()) {
            for (TeamInbox inbox : teamInboxRepository.findAllById(desiredIds)) {
                if (tenantId.equals(inbox.getTenantId()) && !inbox.isArchived()) {
                    validInboxes.put(inbox.getId(), inbox);
                }
            }
        }

        List<TeamInboxMember> existing = teamInboxMemberRepository.findByTenantIdAndMemberId(tenantId, memberId);
        Set<String> existingInboxIds = new java.util.HashSet<>();
        boolean hasPrimary = false;

        for (TeamInboxMember membership : existing) {
            String inboxId = membership.getInbox() != null ? membership.getInbox().getId() : null;
            if (inboxId == null || !validInboxes.containsKey(inboxId)) {
                teamInboxMemberRepository.delete(membership);
            } else {
                existingInboxIds.add(inboxId);
                if (membership.isPrimary()) {
                    hasPrimary = true;
                }
            }
        }
        teamInboxMemberRepository.flush();

        for (Map.Entry<String, TeamInbox> entry : validInboxes.entrySet()) {
            if (!existingInboxIds.contains(entry.getKey())) {
                TeamInboxMember added = TeamInboxMember.builder()
                        .memberId(memberId)
                        .inbox(entry.getValue())
                        .roleInInbox(InboxRole.AGENT)
                        .roundRobinOrder(0)
                        .isPrimary(!hasPrimary)
                        .tenantId(tenantId)
                        .build();
                teamInboxMemberRepository.save(added);
                hasPrimary = true;
            }
        }

        return new ArrayList<>(validInboxes.keySet());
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

        List<TeamInboxMemberResponse> responses = new ArrayList<>(members.size());
        int rotationPosition = 0;
        for (TeamInboxMember member : members.stream().sorted(TeamInboxMember.ROUND_ROBIN_ORDER).toList()) {
            TeammateClientResponse teammate = teammateMap.get(member.getMemberId());
            InboxRole role = member.getRoleInInbox();
            responses.add(TeamInboxMemberResponse.builder()
                    .memberId(member.getMemberId())
                    .roleInInbox(role != null ? role.name() : "AGENT")
                    .roundRobinPosition(role == InboxRole.AGENT ? ++rotationPosition : null)
                    .isPrimary(member.isPrimary())
                    .name(teammate != null ? teammate.getName() : null)
                    .email(teammate != null ? teammate.getEmail() : null)
                    .avatarUrl(teammate != null ? teammate.getAvatarUrl() : null)
                    .build());
        }
        return responses;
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

    private String resolveToAgentId(String idOrUserId, Map<String, TeammateClientResponse> map) {
        if (idOrUserId == null || idOrUserId.isBlank() || map == null)
            return idOrUserId;
        TeammateClientResponse tm = map.get(idOrUserId);
        if (tm != null && tm.getAgentId() != null && !tm.getAgentId().isBlank()) {
            return tm.getAgentId();
        }
        return idOrUserId;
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
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST));

        if (tenantId != null && !tenantId.isBlank() && inbox.getTenantId() != null && !inbox.getTenantId().isBlank()) {
            if (!tenantId.equals(inbox.getTenantId())) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }
        }

        validateUpdateEntitlements(inbox, req);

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
        applyAwayMessage(inbox, req);

        if (req.getMemberIds() != null || req.getSecondaryMemberIds() != null || req.getManagerId() != null) {
            syncInboxMembers(inbox, req);
        }

        TeamInbox saved = teamInboxRepository.save(inbox);
        return mapToDetailResponse(saved);
    }

    private void syncInboxMembers(TeamInbox inbox, UpdateTeamInboxRequest req) {
        Map<String, TeammateClientResponse> teammateMap = fetchTeammatesMap(inbox.getTenantId());
        List<String> primaryIds = req.getMemberIds() != null ? new ArrayList<>(req.getMemberIds()) : new ArrayList<>();
        List<String> secondaryIds = req.getSecondaryMemberIds() != null ? new ArrayList<>(req.getSecondaryMemberIds())
                : new ArrayList<>();
        String managerId = resolveToAgentId(req.getManagerId(), teammateMap);

        boolean isBalanced = inbox.getAssignmentMethod() == AssignmentMethod.BALANCED;
        // Nếu không phải BALANCED (ví dụ ROUND_ROBIN hoặc MANUAL), gộp tất cả secondary
        // vào primary
        if (!isBalanced && !secondaryIds.isEmpty()) {
            for (String sId : secondaryIds) {
                if (!primaryIds.contains(sId)) {
                    primaryIds.add(sId);
                }
            }
            secondaryIds = new ArrayList<>();
        }

        // Nếu managerId chưa nằm trong primaryIds hoặc secondaryIds, ưu tiên đưa vào
        // primary
        if (managerId != null && !managerId.isBlank() && !primaryIds.contains(managerId)
                && !secondaryIds.contains(managerId)) {
            primaryIds.add(0, managerId);
        }

        if (inbox.getMembers() == null) {
            inbox.setMembers(new ArrayList<>());
        }

        // Map existing members theo memberId để tái sử dụng, tránh lỗi UniqueConstraint
        // do INSERT trước DELETE
        Map<String, TeamInboxMember> existingMemberMap = new HashMap<>();
        for (TeamInboxMember m : inbox.getMembers()) {
            if (m.getMemberId() != null) {
                existingMemberMap.put(m.getMemberId(), m);
            }
        }

        int order = 1;
        Set<String> desiredMemberIds = new HashSet<>();

        // 1. Cập nhật hoặc thêm mới primary teammates
        for (String rawMId : primaryIds) {
            String mId = resolveToAgentId(rawMId, teammateMap);
            if (mId == null || mId.isBlank() || desiredMemberIds.contains(mId))
                continue;
            desiredMemberIds.add(mId);

            boolean isManager = mId.equals(managerId);
            TeamInboxMember existing = existingMemberMap.get(mId);
            if (existing != null) {
                existing.setPrimary(true);
                existing.setRoleInInbox(isManager ? InboxRole.MANAGER : InboxRole.AGENT);
                existing.setRoundRobinOrder(order++);
            } else {
                TeamInboxMember newMember = TeamInboxMember.builder()
                        .tenantId(inbox.getTenantId())
                        .memberId(mId)
                        .inbox(inbox)
                        .isPrimary(true)
                        .roleInInbox(isManager ? InboxRole.MANAGER : InboxRole.AGENT)
                        .roundRobinOrder(order++)
                        .build();
                inbox.addMember(newMember);
            }
        }

        // 2. Cập nhật hoặc thêm mới secondary teammates (chỉ khi là BALANCED)
        if (isBalanced) {
            for (String rawMId : secondaryIds) {
                String mId = resolveToAgentId(rawMId, teammateMap);
                if (mId == null || mId.isBlank() || desiredMemberIds.contains(mId))
                    continue;
                desiredMemberIds.add(mId);

                boolean isManager = mId.equals(managerId);
                TeamInboxMember existing = existingMemberMap.get(mId);
                if (existing != null) {
                    existing.setPrimary(false);
                    existing.setRoleInInbox(isManager ? InboxRole.MANAGER : InboxRole.AGENT);
                    existing.setRoundRobinOrder(order++);
                } else {
                    TeamInboxMember newMember = TeamInboxMember.builder()
                            .tenantId(inbox.getTenantId())
                            .memberId(mId)
                            .inbox(inbox)
                            .isPrimary(false)
                            .roleInInbox(isManager ? InboxRole.MANAGER : InboxRole.AGENT)
                            .roundRobinOrder(order++)
                            .build();
                    inbox.addMember(newMember);
                }
            }
        }

        // 3. Xóa các member cũ không còn nằm trong danh sách desired
        inbox.getMembers().removeIf(m -> !desiredMemberIds.contains(m.getMemberId()));
    }

    private void applyOfficeHours(TeamInbox inbox, UpdateTeamInboxRequest req) {
        boolean touched = req.getOfficeHoursEnabled() != null || req.getWorkingDays() != null
                || req.getStartTime() != null || req.getEndTime() != null || req.getTimezone() != null;
        if (!touched) {
            return;
        }

        boolean enabled = req.getOfficeHoursEnabled() != null ? req.getOfficeHoursEnabled()
                : inbox.isOfficeHoursEnabled();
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

    private void applyAwayMessage(TeamInbox inbox, UpdateTeamInboxRequest req) {
        if (req.getOutOfOfficeMessage() != null) {
            String message = req.getOutOfOfficeMessage().trim();
            if (message.length() > MAX_AWAY_MESSAGE_LENGTH) {
                throw new AppException(ErrorCode.INVALID_REQUEST,
                        "Tin nhắn ngoài giờ tối đa " + MAX_AWAY_MESSAGE_LENGTH + " ký tự");
            }
            inbox.setOutOfOfficeMessage(message.isEmpty() ? null : message);
        }
        if (req.getAwayMessageEnabled() != null) {
            inbox.setAwayMessageEnabled(req.getAwayMessageEnabled());
        }
    }

    private void validateCreateEntitlements(CreateTeamInboxRequest request) {
        String tenantId = request.getTenantId();
        long currentInboxes = teamInboxRepository.countByTenantIdAndIsArchivedFalse(tenantId);
        planEntitlementGuard.requireQuotaCapacity(tenantId, "MAX_TEAM_INBOXES", currentInboxes);
        requireAssignmentFeature(tenantId, request.getAssignmentMethod());
        if (request.getMaxAssignmentLimit() != null && request.getMaxAssignmentLimit() > 0) {
            planEntitlementGuard.requireFeature(tenantId, "ASSIGNMENT_LIMITS");
        }
        if (Boolean.TRUE.equals(request.getOfficeHoursEnabled())) {
            planEntitlementGuard.requireFeature(tenantId, "OFFICE_HOURS");
        }
    }

    private void validateUpdateEntitlements(TeamInbox inbox, UpdateTeamInboxRequest request) {
        String tenantId = inbox.getTenantId();
        if (request.getAssignmentMethod() != null) {
            requireAssignmentFeature(tenantId, request.getAssignmentMethod());
        }
        if (request.getMaxAssignmentLimit() != null && request.getMaxAssignmentLimit() > 0) {
            planEntitlementGuard.requireFeature(tenantId, "ASSIGNMENT_LIMITS");
        }
        boolean officeHoursTouched = request.getOfficeHoursEnabled() != null || request.getWorkingDays() != null
                || request.getStartTime() != null || request.getEndTime() != null || request.getTimezone() != null;
        boolean resultingOfficeHoursEnabled = request.getOfficeHoursEnabled() != null
                ? request.getOfficeHoursEnabled()
                : inbox.isOfficeHoursEnabled();
        if ((officeHoursTouched && resultingOfficeHoursEnabled)
                || Boolean.TRUE.equals(request.getAwayMessageEnabled())) {
            planEntitlementGuard.requireFeature(tenantId, "OFFICE_HOURS");
        }
    }

    private void requireAssignmentFeature(String tenantId, AssignmentMethod method) {
        if (method == AssignmentMethod.ROUND_ROBIN) {
            planEntitlementGuard.requireFeature(tenantId, "ROUND_ROBIN_ASSIGNMENT");
        } else if (method == AssignmentMethod.BALANCED) {
            planEntitlementGuard.requireFeature(tenantId, "BALANCED_ASSIGNMENT");
        } else if (method == AssignmentMethod.SKILL_BASED) {
            planEntitlementGuard.requireFeature(tenantId, "SKILL_BASED_ROUTING");
        }
    }

    @Transactional(readOnly = true)
    public List<TeamInboxDetailResponse> getDetailedInboxesByTenantId(String tenantId) {
        List<TeamInbox> list = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId);
        return list.stream()
                .map(this::mapToDetailResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<TeamInboxSummaryResponse> getInboxSummariesByTenantId(
            String tenantId) {
        List<TeamInboxRepository.ActiveInboxMemberRow> rows =
                teamInboxRepository.findActiveInboxMemberRows(tenantId);
        Map<String, TeamInboxSummaryResponse> byInbox = new java.util.LinkedHashMap<>();
        for (TeamInboxRepository.ActiveInboxMemberRow row : rows) {
            TeamInboxSummaryResponse summary = byInbox.computeIfAbsent(
                    row.getInboxId(),
                    id -> TeamInboxSummaryResponse.builder()
                            .id(id)
                            .name(row.getInboxName())
                            .archived(row.isArchived())
                            .members(new ArrayList<>())
                            .build());
            if (row.getMemberId() != null && !row.getMemberId().isBlank()) {
                summary.getMembers().add(new TeamInboxSummaryResponse.MemberRef(row.getMemberId()));
            }
        }
        return new ArrayList<>(byInbox.values());
    }

    @Transactional(readOnly = true)
    public PageResponse<TeamInboxDetailResponse> getDetailedInboxesByTenantIdPaged(
            String tenantId, String query, int page, int size) {
        return getDetailedInboxesByTenantIdPaged(tenantId, query, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<TeamInboxDetailResponse> getDetailedInboxesByTenantIdPaged(
            String tenantId, String query, String status, int page, int size) {
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(
                Math.max(0, page),
                size > 0 ? size : 10,
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,
                        "createdAt"));

        org.springframework.data.domain.Page<TeamInbox> pageResult;
        String cleanQuery = (query != null && !query.isBlank()) ? query.trim() : null;

        if ("ARCHIVED".equalsIgnoreCase(status) || "INACTIVE".equalsIgnoreCase(status)) {
            pageResult = teamInboxRepository.findByTenantIdAndQueryArchived(tenantId, cleanQuery, pageable);
        } else if ("ALL".equalsIgnoreCase(status)) {
            pageResult = teamInboxRepository.findByTenantIdAndQueryAll(tenantId, cleanQuery, pageable);
        } else {
            pageResult = teamInboxRepository.findByTenantIdAndQueryActive(tenantId, cleanQuery, pageable);
        }

        List<TeamInboxDetailResponse> content = pageResult.getContent().stream()
                .map(this::mapToDetailResponse)
                .collect(Collectors.toList());

        return PageResponse.<TeamInboxDetailResponse>builder()
                .items(content)
                .totalItems(pageResult.getTotalElements())
                .page(pageResult.getNumber())
                .size(pageResult.getSize())
                .totalPages(pageResult.getTotalPages())
                .hasNext(pageResult.hasNext())
                .hasPrevious(pageResult.hasPrevious())
                .build();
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

    @Transactional(readOnly = true)
    public InboxDeactivationImpactResponse getDeactivationImpact(String inboxId, String tenantId) {
        TeamInbox inbox = teamInboxRepository.findById(inboxId)
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Team Inbox không tồn tại"));

        if (tenantId != null && !tenantId.isBlank() && !tenantId.equals(inbox.getTenantId())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Inbox không thuộc workspace hiện tại");
        }

        long openCount = conversationRepository.countOpenConversationsByInboxId(inboxId);
        int mappedChannelCount = mappingRepository.findByInboxId(inboxId).size();

        Optional<TeamInbox> defaultInboxOpt = teamInboxRepository.findByTenantIdAndIsDefaultTrue(inbox.getTenantId());

        return InboxDeactivationImpactResponse.builder()
                .inboxId(inbox.getId())
                .inboxName(inbox.getName())
                .isDefault(inbox.isDefault())
                .isArchived(inbox.isArchived())
                .openConversationCount(openCount)
                .mappedChannelCount(mappedChannelCount)
                .defaultInboxId(defaultInboxOpt.map(TeamInbox::getId).orElse(null))
                .defaultInboxName(defaultInboxOpt.map(TeamInbox::getName).orElse(null))
                .build();
    }

    @Transactional
    public TeamInboxDetailResponse toggleInboxStatus(String inboxId, String tenantId, DeactivateInboxRequest req) {
        TeamInbox inbox = teamInboxRepository.findById(inboxId)
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Team Inbox không tồn tại"));

        if (tenantId != null && !tenantId.isBlank() && !tenantId.equals(inbox.getTenantId())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Inbox không thuộc workspace hiện tại");
        }

        boolean willArchive = req.isArchived();

        if (willArchive) {
            // 1. Bảo vệ Default Inbox
            if (inbox.isDefault()) {
                throw new AppException(ErrorCode.CANNOT_DEACTIVATE_DEFAULT_INBOX);
            }

            // 2. Kiểm tra Open Conversations
            long openCount = conversationRepository.countOpenConversationsByInboxId(inboxId);
            if (openCount > 0) {
                if (!Boolean.TRUE.equals(req.getTransferOpenConversations())) {
                    // CHẶN CỨNG: Bắt buộc giải quyết hết hoặc chuyển giao
                    throw new AppException(ErrorCode.INBOX_HAS_OPEN_CONVERSATIONS,
                            "Hòm thư còn " + openCount
                                    + " cuộc hội thoại đang xử lý. Vui lòng giải quyết hết (Resolve) hoặc chọn chuyển sang hòm thư mặc định.");
                }

                // Chuyển toàn bộ hội thoại mở sang targetInbox (mặc định là default inbox)
                TeamInbox targetInbox = null;
                if (req.getTargetInboxId() != null && !req.getTargetInboxId().isBlank()) {
                    targetInbox = teamInboxRepository.findById(req.getTargetInboxId())
                            .filter(t -> !t.isArchived())
                            .orElse(null);
                }
                if (targetInbox == null) {
                    targetInbox = teamInboxRepository.findByTenantIdAndIsDefaultTrue(inbox.getTenantId())
                            .filter(t -> !t.isArchived())
                            .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST,
                                    "Không tìm thấy hòm thư mặc định khả dụng để tiếp nhận hội thoại"));
                }

                if (targetInbox.getId().equals(inbox.getId())) {
                    throw new AppException(ErrorCode.INVALID_REQUEST,
                            "Hòm thư đích không thể trùng với hòm thư đang vô hiệu hóa");
                }

                List<Conversation> openConvs = conversationRepository.findOpenConversationsByInboxId(inboxId);
                LocalDateTime now = LocalDateTime.now();
                for (Conversation conv : openConvs) {
                    conv.setInbox(targetInbox);
                    conv.setLastHandoffAt(now);
                    conv.setUpdatedAt(now);
                }
                conversationRepository.saveAll(openConvs);
                log.info("Migrated {} open conversations from inbox {} to target inbox {}", openConvs.size(), inboxId,
                        targetInbox.getId());
            }

            inbox.setArchived(true);
            log.info("Deactivated inbox {}", inboxId);
        } else {
            // Re-activating an archived inbox consumes one active-inbox slot.
            if (inbox.isArchived()) {
                long currentInboxes = teamInboxRepository.countByTenantIdAndIsArchivedFalse(inbox.getTenantId());
                planEntitlementGuard.requireQuotaCapacity(inbox.getTenantId(), "MAX_TEAM_INBOXES", currentInboxes);
            }
            inbox.setArchived(false);
            log.info("Re-activated inbox {}", inboxId);
        }

        inbox.setUpdatedAt(LocalDateTime.now());
        TeamInbox saved = teamInboxRepository.save(inbox);
        return mapToDetailResponse(saved);
    }

    private TeamInboxDetailResponse mapToDetailResponse(TeamInbox inbox) {
        List<TeamInboxMemberResponse> memberResponses = getMembersByInboxId(inbox.getId(), null);

        boolean isBalanced = inbox.getAssignmentMethod() == AssignmentMethod.BALANCED;
        if (!isBalanced) {
            // Với MANUAL hoặc ROUND_ROBIN, tất cả thành viên trong inbox đều là Primary
            memberResponses = memberResponses.stream()
                    .map(m -> m.toBuilder().isPrimary(true).build())
                    .collect(Collectors.toList());
        } else {
            // Với BALANCED, nếu toàn bộ member đều có isPrimary == false (legacy data)
            boolean hasPrimary = memberResponses.stream().anyMatch(TeamInboxMemberResponse::isPrimary);
            if (!hasPrimary && !memberResponses.isEmpty()) {
                memberResponses = memberResponses.stream()
                        .map(m -> m.toBuilder().isPrimary(true).build())
                        .collect(Collectors.toList());
            }
        }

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
                .isArchived(inbox.isArchived())
                .officeHoursEnabled(inbox.isOfficeHoursEnabled())
                .workingDays(inbox.getWorkingDays())
                .startTime(inbox.getStartTime())
                .endTime(inbox.getEndTime())
                .timezone(inbox.getTimezone())
                .awayMessageEnabled(Boolean.TRUE.equals(inbox.getAwayMessageEnabled()))
                .outOfOfficeMessage(inbox.getOutOfOfficeMessage())
                .members(memberResponses)
                .build();
    }

}
