package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.membershipservice.dto.request.UpdateMemberPermissionsRequest;
import iuh.fit.membershipservice.dto.response.TeammateResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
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

    public MemberService(MemberRepository memberRepository,
            StringRedisTemplate redisTemplate,
            IdentityClient identityClient,
            RoleDefaults roleDefaults,
            MemberAccessService memberAccessService,
            MemberCacheEvictor memberCacheEvictor) {
        this.memberRepository = memberRepository;
        this.redisTemplate = redisTemplate;
        this.identityClient = identityClient;
        this.roleDefaults = roleDefaults;
        this.objectMapper = new ObjectMapper();
        this.memberAccessService = memberAccessService;
        this.memberCacheEvictor = memberCacheEvictor;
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
        return memberRepository.findByUserId(userId);
    }

    public TenantMember getMemberByTenantIdAndUserId(String tenantId, String userId) {
        return memberRepository.findByTenantIdAndUserId(tenantId, userId).orElse(null);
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

        return members.stream()
                .filter(m -> actorIds == null || actorIds.isEmpty()
                        || actorIds.contains(m.getId()) || actorIds.contains(m.getUserId()))
                // 1. Lọc theo Status
                .filter(m -> status == null || m.getStatus() == status)
                // 2. Lọc theo SeatType
                .filter(m -> seatType == null || m.getSeatType() == seatType)
                // 3. Map sang TeammateResponse
                .map(m -> {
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
                    String permSummary = (m.getRole() == MembershipRole.OWNER) ? "Complete Access" : "Limited Access";

                    return TeammateResponse.builder()
                            .id(m.getId())
                            .tenantId(m.getTenantId())
                            .userId(m.getUserId())
                            .agentId(m.getId())
                            .name(name)
                            .email(email)
                            .avatarUrl(user != null ? user.getAvatarUrl() : null)
                            .role(m.getRole())
                            .status(m.getStatus())
                            .seatType(m.getSeatType() != null ? m.getSeatType() : SeatType.FULL_SEAT)
                            .copilotAccess(copilot)
                            .permissionSummary(permSummary)
                            .teams(List.of())
                            .twoFactorEnabled(false)
                            .alias(null)
                            .customPermissions(m.getCustomPermissions())
                            .joinedAt(m.getJoinedAt())
                            .build();
                })
                // 4. Lọc theo Query Search (Tên hoặc Email)
                .filter(t -> {
                    if (query == null || query.isBlank())
                        return true;
                    String q = query.trim().toLowerCase();
                    return (t.getName() != null && t.getName().toLowerCase().contains(q)) ||
                            (t.getEmail() != null && t.getEmail().toLowerCase().contains(q));
                })
                // 5. Lọc theo Copilot Access
                .filter(t -> {
                    if (copilotAccess == null || copilotAccess.isBlank() || "ANY".equalsIgnoreCase(copilotAccess))
                        return true;
                    return copilotAccess.equalsIgnoreCase(t.getCopilotAccess());
                })
                // 6. Lọc theo Alias
                .filter(t -> {
                    if (alias == null || alias.isBlank() || "ANY".equalsIgnoreCase(alias))
                        return true;
                    return t.getAlias() != null && t.getAlias().toLowerCase().contains(alias.trim().toLowerCase());
                })
                .limit(limit > 0 ? limit : 100)
                .collect(Collectors.toList());
    }

    private String resolveCopilotAccess(TenantMember member) {
        if (member.getRole() == MembershipRole.OWNER)
            return "Unlimited";
        if (member.getCustomPermissions() != null) {
            Object copilotNode = member.getCustomPermissions().get("copilot");
            if (copilotNode instanceof Map) {
                Object access = ((Map<?, ?>) copilotNode).get("access");
                if ("UNLIMITED_USAGE".equals(access))
                    return "Unlimited";
                if ("INCLUDED_USAGE".equals(access))
                    return "Included";
                if ("OFF".equals(access))
                    return "Off";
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
            boolean roleChanged = request.getRole() != member.getRole();
            member.setRole(request.getRole());
            if (roleChanged && request.getCustomPermissions() == null) {
                // Changing the built-in role must not retain a stale per-member snapshot.
                member.setCustomPermissions(null);
                if (request.getRole() != MembershipRole.CUSTOM) {
                    member.setCustomRole(null);
                }
            }
        }
        if (request.getSeatType() != null) {
            member.setSeatType(request.getSeatType());
        }
        if (request.getCustomPermissions() != null) {
            member.setCustomPermissions(request.getCustomPermissions());
        }

        memberRepository.save(member);

        memberCacheEvictor.evictAfterCommit(member.getTenantId(), member.getUserId());

        return member;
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

        if (member == null) {
            return "{}";
        }

        try {
            // Owner -> toàn quyền; còn lại: customPermissions -> customRole -> default theo role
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
