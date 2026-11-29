package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.membershipservice.dto.request.QuickUpdateTeammateRequest;
import iuh.fit.membershipservice.dto.request.SyncMemberInboxesRequest;
import iuh.fit.membershipservice.dto.request.UpdateMemberPermissionsRequest;
import iuh.fit.membershipservice.dto.response.PagedTeammatesResponse;
import iuh.fit.membershipservice.dto.response.TeamInboxSummaryDto;
import iuh.fit.membershipservice.dto.response.TeammateResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MemberService {
    private final MemberRepository memberRepository;
    private final StringRedisTemplate redisTemplate;
    private final IdentityClient identityClient;
    private final RoleDefaults roleDefaults;
    private final ObjectMapper objectMapper;
    private final MemberAccessService memberAccessService;
    private final MemberCacheEvictor memberCacheEvictor;
    private final ConversationClient conversationClient;
    private final PlanAgentLimitService planAgentLimitService;
    private final TenantCustomRoleRepository customRoleRepository;

    public MemberService(MemberRepository memberRepository,
            StringRedisTemplate redisTemplate,
            IdentityClient identityClient,
            RoleDefaults roleDefaults,
            MemberAccessService memberAccessService,
            MemberCacheEvictor memberCacheEvictor) {
        this(memberRepository, redisTemplate, identityClient, roleDefaults, memberAccessService,
                memberCacheEvictor, null, null, null);
    }

    public MemberService(MemberRepository memberRepository,
            StringRedisTemplate redisTemplate,
            IdentityClient identityClient,
            RoleDefaults roleDefaults,
            MemberAccessService memberAccessService,
            MemberCacheEvictor memberCacheEvictor,
            ConversationClient conversationClient,
            PlanAgentLimitService planAgentLimitService) {
        this(memberRepository, redisTemplate, identityClient, roleDefaults, memberAccessService,
                memberCacheEvictor, conversationClient, planAgentLimitService, null);
    }

    @Autowired
    public MemberService(MemberRepository memberRepository,
            StringRedisTemplate redisTemplate,
            IdentityClient identityClient,
            RoleDefaults roleDefaults,
            MemberAccessService memberAccessService,
            MemberCacheEvictor memberCacheEvictor,
            ConversationClient conversationClient,
            PlanAgentLimitService planAgentLimitService,
            TenantCustomRoleRepository customRoleRepository) {
        this.memberRepository = memberRepository;
        this.redisTemplate = redisTemplate;
        this.identityClient = identityClient;
        this.roleDefaults = roleDefaults;
        this.objectMapper = new ObjectMapper();
        this.memberAccessService = memberAccessService;
        this.memberCacheEvictor = memberCacheEvictor;
        this.conversationClient = conversationClient;
        this.planAgentLimitService = planAgentLimitService;
        this.customRoleRepository = customRoleRepository;
    }

    @Transactional
    public TenantMember create(CreateTenantMemberRequest request) {
        Optional<TenantMember> existing = memberRepository.findByTenantIdAndUserId(request.getTenantId(),
                request.getUserId());
        if (existing.isPresent()) {
            return existing.get();
        }

        TenantMember tenantMember = TenantMember.builder()
                .tenantId(request.getTenantId())
                .userId(request.getUserId())
                .role(MembershipRole.OWNER)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(request.getJoinedAt() == null ? LocalDateTime.now(ZoneOffset.UTC) : request.getJoinedAt())
                .build();

        return memberRepository.save(tenantMember);
    }

    public String getAgentByUserIdAndTenantId(String userId, String tenantId) {
        if (userId == null)
            return null;
        if (tenantId == null)
            return userId;

        TenantMember member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElse(null);

        return member != null ? member.getId() : userId;
    }

    public List<TenantMember> getMembershipsByUserId(String userId) {
        return memberRepository.findByUserId(userId).stream()
                .filter(member -> member.getStatus() == MembershipStatus.ACTIVE)
                .toList();
    }

    @Transactional(readOnly = true)
    public TenantMember getMemberByTenantIdAndUserId(String tenantId, String userId) {
        TenantMember member = memberRepository.findByTenantIdAndUserId(tenantId, userId).orElse(null);
        if (member != null) {
            member.setEffectivePermissions(
                    member.getStatus() == MembershipStatus.ACTIVE
                            ? roleDefaults.resolve(member)
                            : Map.of());
        }
        return member;
    }

    public List<TeammateResponse> getTeammatesByTenant(
            String tenantId,
            String query,
            MembershipStatus status,
            SeatType seatType,
            String copilotAccess,
            String alias) {
        return getTeammatesByTenant(tenantId, query, status, seatType, copilotAccess, alias, 100);
    }

    public List<TeammateResponse> getTeammatesByTenant(
            String tenantId,
            String query,
            MembershipStatus status,
            SeatType seatType,
            String copilotAccess,
            String alias,
            int limit) {

        return getTeammatesByTenant(
                tenantId, query, status, seatType, copilotAccess, alias, limit, Set.of());
    }

    public List<TeammateResponse> getTeammatesByTenant(
            String tenantId,
            String query,
            MembershipStatus status,
            SeatType seatType,
            String copilotAccess,
            String alias,
            int limit,
            Set<String> actorIds) {

        List<TenantMember> members = memberRepository.findByTenantId(tenantId);
        Map<String, List<TeamInboxSummaryDto>> teamsByMember = resolveTeamsByMember(tenantId);

        return members.stream()
                .filter(m -> actorIds == null || actorIds.isEmpty()
                        || actorIds.contains(m.getId()) || actorIds.contains(m.getUserId()))
                .filter(m -> status == null || m.getStatus() == status)
                .filter(m -> seatType == null || m.getSeatType() == seatType)
                .map(m -> toTeammateResponse(m, teamsByMember))
                .filter(t -> matchesQuery(t, query))
                .filter(t -> matchesCopilot(t, copilotAccess))
                .filter(t -> {
                    if (alias == null || alias.isBlank() || "ANY".equalsIgnoreCase(alias))
                        return true;
                    return t.getAlias() != null && t.getAlias().toLowerCase().contains(alias.trim().toLowerCase());
                })
                .limit(limit > 0 ? limit : 100)
                .collect(Collectors.toList());
    }

    public PagedTeammatesResponse getTeammatesByTenantPaged(
            String tenantId,
            String query,
            MembershipStatus status,
            SeatType seatType,
            String copilotAccess,
            String teamInboxId,
            String sortBy,
            String sortDir,
            int page,
            int pageSize) {

        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(pageSize, 1), 100);

        List<TenantMember> allMembers = memberRepository.findByTenantId(tenantId);
        long activeCount = allMembers.stream().filter(m -> m.getStatus() == MembershipStatus.ACTIVE).count();
        long suspendedCount = allMembers.stream().filter(m -> m.getStatus() == MembershipStatus.SUSPENDED).count();

        Map<String, List<TeamInboxSummaryDto>> teamsByMember = resolveTeamsByMember(tenantId);

        List<TeammateResponse> filtered = allMembers.stream()
                .filter(m -> status == null || m.getStatus() == status)
                .filter(m -> seatType == null || m.getSeatType() == seatType)
                .map(m -> toTeammateResponse(m, teamsByMember))
                .filter(t -> matchesQuery(t, query))
                .filter(t -> matchesCopilot(t, copilotAccess))
                .filter(t -> matchesTeamInbox(t, teamInboxId))
                .sorted(buildComparator(sortBy, sortDir))
                .collect(Collectors.toList());

        long total = filtered.size();
        int fromIdx = Math.min((safePage - 1) * safeSize, filtered.size());
        int toIdx = Math.min(fromIdx + safeSize, filtered.size());

        return PagedTeammatesResponse.builder()
                .items(filtered.subList(fromIdx, toIdx))
                .total(total)
                .page(safePage)
                .pageSize(safeSize)
                .activeCount(activeCount)
                .suspendedCount(suspendedCount)
                .build();
    }

    @Transactional
    public TeammateResponse quickUpdateTeammate(
            String memberId,
            String callerId,
            QuickUpdateTeammateRequest request) {
        if (request == null || (request.getStatus() == null && request.getCopilotAccess() == null)) {
            throw new AppException(ErrorCode.INVALID_KEY);
        }
        TenantMember member = memberRepository.findById(memberId)
                .orElseThrow(() -> new AppException(ErrorCode.MEMBER_NOT_EXISTED));
        TenantMember caller = memberAccessService.requireTeamManager(member.getTenantId(), callerId);
        if (caller.getId().equals(member.getId()) || member.getRole() == MembershipRole.OWNER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (member.getRole() == MembershipRole.ADMIN && !memberAccessService.isAdmin(caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        if (request.getStatus() != null) {
            MembershipStatus nextStatus = request.getStatus();
            if (nextStatus != MembershipStatus.ACTIVE && nextStatus != MembershipStatus.SUSPENDED) {
                throw new AppException(ErrorCode.INVALID_KEY);
            }
            if (nextStatus == MembershipStatus.ACTIVE
                    && member.getStatus() != MembershipStatus.ACTIVE
                    && planAgentLimitService != null) {
                planAgentLimitService.assertCanAddAgent(member.getTenantId());
            }
            member.setStatus(nextStatus);
        }

        if (request.getCopilotAccess() != null) {
            String normalizedCopilot = normalizeCopilotAccessValue(request.getCopilotAccess());
            Map<String, Object> nextPerms = member.getCustomPermissions() != null
                    ? new HashMap<>(member.getCustomPermissions())
                    : new HashMap<>(roleDefaults.resolve(member));
            Map<String, Object> copilotNode = new HashMap<>();
            copilotNode.put("access", normalizedCopilot);
            nextPerms.put("copilot", copilotNode);
            member.setCustomPermissions(nextPerms);
        }

        TenantMember saved = memberRepository.save(member);
        memberCacheEvictor.evictAfterCommit(saved.getTenantId(), saved.getUserId());

        Map<String, List<TeamInboxSummaryDto>> teamsByMember = resolveTeamsByMember(saved.getTenantId());
        return toTeammateResponse(saved, teamsByMember);
    }

    private String normalizeCopilotAccessValue(String raw) {
        String val = raw.trim().toUpperCase();
        return switch (val) {
            case "UNLIMITED", "UNLIMITED_USAGE" -> "UNLIMITED_USAGE";
            case "INCLUDED", "INCLUDED_USAGE" -> "INCLUDED_USAGE";
            case "OFF", "NONE" -> "OFF";
            default -> throw new AppException(ErrorCode.INVALID_KEY);
        };
    }

    private Map<String, List<TeamInboxSummaryDto>> resolveTeamsByMember(String tenantId) {
        if (conversationClient == null || tenantId == null || tenantId.isBlank()) {
            return Map.of();
        }
        try {
            List<TeamInboxSummaryDto> inboxes = conversationClient.getDetailedInboxesByTenant(tenantId);
            if (inboxes == null || inboxes.isEmpty()) {
                return Map.of();
            }
            Map<String, List<TeamInboxSummaryDto>> map = new HashMap<>();
            for (TeamInboxSummaryDto inbox : inboxes) {
                if (inbox == null || inbox.isArchived() || inbox.getMembers() == null) {
                    continue;
                }
                for (TeamInboxSummaryDto.MemberRef ref : inbox.getMembers()) {
                    if (ref != null && ref.getMemberId() != null && !ref.getMemberId().isBlank()) {
                        map.computeIfAbsent(ref.getMemberId(), k -> new ArrayList<>()).add(inbox);
                    }
                }
            }
            return map;
        } catch (Exception e) {
            log.warn("Could not fetch team inboxes for tenantId={}: {}", tenantId, e.getMessage());
            return Map.of();
        }
    }

    private TeammateResponse toTeammateResponse(
            TenantMember m,
            Map<String, List<TeamInboxSummaryDto>> teamsByMember) {
        UserResponse user = null;
        try {
            user = identityClient.findUserById(m.getUserId());
        } catch (Exception e) {
            log.warn("Could not fetch user info for userId={}: {}", m.getUserId(), e.getMessage());
        }

        String name = "Teammate";
        String email = "teammate@workspace.com";

        if (user != null) {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                email = user.getEmail();
            }

            String firstName = user.getFirstName() != null ? user.getFirstName() : "";
            String lastName = user.getLastName() != null ? user.getLastName() : "";
            String fullName = (firstName + " " + lastName).trim();
            if (!fullName.isBlank()) {
                name = fullName;
            } else if (!email.equals("teammate@workspace.com")) {
                name = email.split("@")[0];
            }
        }

        String copilot = resolveCopilotAccess(m);
        TenantCustomRole customRole = m.getCustomRole();
        String customRoleId = customRole != null ? customRole.getId() : null;
        String customRoleName = customRole != null ? customRole.getName() : null;
        String roleLabel = resolveRoleLabel(m, customRoleName);
        String permSummary = resolvePermissionSummary(m, customRoleName);

        // Merge matches by memberId or userId in case TeamInboxMember stored either
        // identifier
        Map<String, String> uniqueTeams = new LinkedHashMap<>();
        for (TeamInboxSummaryDto inbox : teamsByMember.getOrDefault(m.getId(), List.of())) {
            uniqueTeams.putIfAbsent(inbox.getId(), inbox.getName());
        }
        for (TeamInboxSummaryDto inbox : teamsByMember.getOrDefault(m.getUserId(), List.of())) {
            uniqueTeams.putIfAbsent(inbox.getId(), inbox.getName());
        }

        return TeammateResponse.builder()
                .id(m.getId())
                .tenantId(m.getTenantId())
                .userId(m.getUserId())
                .agentId(m.getId())
                .name(name)
                .email(email)
                .avatarUrl(user != null ? user.getAvatarUrl() : null)
                .role(m.getRole())
                .roleLabel(roleLabel)
                .customRoleId(customRoleId)
                .customRoleName(customRoleName)
                .status(m.getStatus())
                .seatType(m.getSeatType() != null ? m.getSeatType() : SeatType.FULL_SEAT)
                .copilotAccess(copilot)
                .permissionSummary(permSummary)
                .teams(new ArrayList<>(uniqueTeams.values()))
                .teamIds(new ArrayList<>(uniqueTeams.keySet()))
                .twoFactorEnabled(false)
                .alias(null)
                .customPermissions(m.getCustomPermissions())
                .effectivePermissions(roleDefaults.resolve(m))
                .joinedAt(m.getJoinedAt())
                .build();
    }

    private String resolveRoleLabel(TenantMember m, String customRoleName) {
        if (m.getRole() == MembershipRole.OWNER)
            return "Owner";
        if (m.getRole() == MembershipRole.ADMIN)
            return "Admin";
        if (m.getRole() == MembershipRole.CUSTOM && customRoleName != null && !customRoleName.isBlank()) {
            return customRoleName;
        }
        return "Agent";
    }

    private String resolvePermissionSummary(TenantMember m, String customRoleName) {
        if (m.getRole() == MembershipRole.OWNER || m.getRole() == MembershipRole.ADMIN) {
            return "Complete Access";
        }
        if (m.getRole() == MembershipRole.CUSTOM && customRoleName != null && !customRoleName.isBlank()) {
            return customRoleName;
        }
        return "Limited Access";
    }

    private boolean matchesQuery(TeammateResponse t, String query) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.trim().toLowerCase();
        return (t.getName() != null && t.getName().toLowerCase().contains(q))
                || (t.getEmail() != null && t.getEmail().toLowerCase().contains(q));
    }

    private boolean matchesCopilot(TeammateResponse t, String copilotAccess) {
        if (copilotAccess == null || copilotAccess.isBlank() || "ANY".equalsIgnoreCase(copilotAccess)) {
            return true;
        }
        return copilotAccess.equalsIgnoreCase(t.getCopilotAccess());
    }

    private boolean matchesTeamInbox(TeammateResponse t, String teamInboxId) {
        if (teamInboxId == null || teamInboxId.isBlank() || "ANY".equalsIgnoreCase(teamInboxId)) {
            return true;
        }
        List<String> ids = t.getTeamIds() != null ? t.getTeamIds() : List.of();
        if ("NONE".equalsIgnoreCase(teamInboxId)) {
            return ids.isEmpty();
        }
        return ids.contains(teamInboxId);
    }

    private Comparator<TeammateResponse> buildComparator(String sortBy, String sortDir) {
        String field = sortBy == null ? "name" : sortBy.trim().toLowerCase();
        Comparator<TeammateResponse> cmp = switch (field) {
            case "joinedat", "joined_at" -> Comparator.comparing(
                    TeammateResponse::getJoinedAt,
                    Comparator.nullsLast(Comparator.naturalOrder()));
            case "role" -> Comparator.comparing(
                    t -> t.getRoleLabel() != null ? t.getRoleLabel().toLowerCase() : "");
            default -> Comparator.comparing(
                    t -> t.getName() != null ? t.getName().toLowerCase() : "");
        };
        return "desc".equalsIgnoreCase(sortDir) ? cmp.reversed() : cmp;
    }

    private String resolveCopilotAccess(TenantMember member) {
        if (member.getRole() == MembershipRole.OWNER)
            return "Unlimited";
        if (member.getCustomPermissions() != null) {
            Object copilotNode = member.getCustomPermissions().get("copilot");
            if (copilotNode instanceof Map) {
                Object access = ((Map<?, ?>) copilotNode).get("access");
                if ("OFF".equals(access))
                    return "Off";
                if ("UNLIMITED_USAGE".equals(access) || "INCLUDED_USAGE".equals(access))
                    return "Unlimited";
            }
        }
        return "Unlimited";
    }

    @Transactional
    public TenantMember updateMemberPermissions(String memberId, String callerId,
            UpdateMemberPermissionsRequest request) {
        TenantMember member = memberRepository.findById(memberId)
                .orElseThrow(() -> new AppException(ErrorCode.MEMBER_NOT_EXISTED));
        TenantMember caller = memberAccessService.requireTeamManager(member.getTenantId(), callerId);
        if (caller.getId().equals(member.getId()) || member.getRole() == MembershipRole.OWNER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (member.getRole() == MembershipRole.ADMIN && !memberAccessService.isAdmin(caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        memberAccessService.requireAssignableRole(caller, request.getRole());

        if (request.getRole() != null) {
            MembershipRole previousRole = member.getRole();
            String previousCustomRoleId = member.getCustomRole() == null ? null : member.getCustomRole().getId();
            member.setRole(request.getRole());
            if (request.getRole() == MembershipRole.CUSTOM) {
                if (request.getCustomRoleId() != null && !request.getCustomRoleId().isBlank()
                        && customRoleRepository != null) {
                    TenantCustomRole customRole = customRoleRepository.findById(request.getCustomRoleId())
                            .filter(r -> r.getTenantId() == null || member.getTenantId().equals(r.getTenantId()))
                            .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
                    member.setCustomRole(customRole);
                }
            } else {
                member.setCustomRole(null);
            }
            String currentCustomRoleId = member.getCustomRole() == null ? null : member.getCustomRole().getId();
            boolean roleChanged = previousRole != member.getRole()
                    || !Objects.equals(previousCustomRoleId, currentCustomRoleId);
            if (roleChanged && request.getCustomPermissions() == null) {
                // Replacing the assigned role also replaces the old per-member snapshot.
                member.setCustomPermissions(null);
            }
        }
        if (request.getSeatType() != null) {
            member.setSeatType(request.getSeatType());
        }
        if (Boolean.TRUE.equals(request.getClearCustomPermissions())) {
            member.setCustomPermissions(null);
        } else if (request.getCustomPermissions() != null) {
            member.setCustomPermissions(request.getCustomPermissions());
        }

        memberRepository.save(member);

        memberCacheEvictor.evictAfterCommit(member.getTenantId(), member.getUserId());

        return member;
    }

    @Transactional
    public TeammateResponse syncMemberInboxes(String memberId, String callerId, List<String> inboxIds) {
        TenantMember member = memberRepository.findById(memberId)
                .orElseThrow(() -> new AppException(ErrorCode.MEMBER_NOT_EXISTED));
        memberAccessService.requireTeamManager(member.getTenantId(), callerId);

        if (conversationClient != null) {
            conversationClient.syncMemberInboxes(
                    member.getId(),
                    new SyncMemberInboxesRequest(member.getTenantId(), inboxIds != null ? inboxIds : List.of()));
        }

        Map<String, List<TeamInboxSummaryDto>> teamsByMember = resolveTeamsByMember(member.getTenantId());
        return toTeammateResponse(member, teamsByMember);
    }

    @Transactional
    public void removeMember(String memberId, String callerId) {
        TenantMember member = memberRepository.findById(memberId)
                .orElseThrow(() -> new AppException(ErrorCode.MEMBER_NOT_EXISTED));
        TenantMember caller = memberAccessService.requireTeamManager(member.getTenantId(), callerId);

        if (caller.getId().equals(member.getId()) || member.getRole() == MembershipRole.OWNER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (member.getRole() == MembershipRole.ADMIN && !memberAccessService.isAdmin(caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        if (conversationClient != null) {
            try {
                conversationClient.syncMemberInboxes(
                        member.getId(),
                        new SyncMemberInboxesRequest(member.getTenantId(), List.of()));
            } catch (Exception e) {
                log.warn("Could not clear team inboxes before removing memberId={}: {}", member.getId(), e.getMessage());
            }
        }

        memberRepository.delete(member);
        memberCacheEvictor.evictAfterCommit(member.getTenantId(), member.getUserId());
    }

    /**
     * Tra cứu DB khi Cache Miss, chuyển customPermissions thành JSON String và nạp
     * lại vào Redis Cache.
     */
    public String getMemberPermissionsJson(String tenantId, String userId) {
        String cacheKey = "perm:" + tenantId + ":" + userId;

        // 1. Tìm thông tin Member trong DB
        TenantMember member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElse(null);

        if (member == null || member.getStatus() != MembershipStatus.ACTIVE) {
            log.info("Returning empty permissions for missing or non-active member: tenantId={}, userId={}, status={}",
                    tenantId, userId, member != null ? member.getStatus() : "NOT_FOUND");
            return "{}";
        }

        try {
            // Owner -> toàn quyền; còn lại: customPermissions -> customRole -> default theo
            // role
            Map<String, Object> permsMap = roleDefaults.resolve(member);

            String jsonPermissions = objectMapper.writeValueAsString(permsMap);

            // 2. Cập nhật lại Redis Cache với TTL 30 phút
            redisTemplate.opsForValue().set(cacheKey, jsonPermissions, Duration.ofMinutes(30));
            log.info("Populated Redis cache for key={} with permissions={}", cacheKey, jsonPermissions);

            return jsonPermissions;
        } catch (Exception e) {
            log.error("Failed to serialize permissions JSON for tenantId={}, userId={}", tenantId, userId, e);
            return "{}";
        }
    }
}
