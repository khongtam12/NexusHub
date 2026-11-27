package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.dto.request.CreateCustomRoleRequest;
import iuh.fit.membershipservice.dto.response.CustomRoleResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CustomRoleService {
    private final TenantCustomRoleRepository customRoleRepository;
    private final MemberAccessService memberAccessService;
    private final MemberRepository memberRepository;
    private final MemberCacheEvictor memberCacheEvictor;
    private final RoleDefaults roleDefaults;

    public List<CustomRoleResponse> getCustomRolesByTenantId(String tenantId) {
        Map<String, CustomRoleResponse> uniqueRoles = new LinkedHashMap<>();
        Map<String, Integer> activeCountsByRoleKey = countActiveMembersByRole(tenantId);

        customRoleRepository.findAllRolesForTenant(tenantId).forEach(r -> {
            String key = resolveRoleKey(r);
            if (key != null) {
                uniqueRoles.putIfAbsent(key, toResponse(r, activeCountsByRoleKey.getOrDefault(key, 0)));
            }
        });

        return uniqueRoles.values().stream().toList();
    }

    private Map<String, Integer> countActiveMembersByRole(String tenantId) {
        Map<String, Integer> counts = new HashMap<>();
        List<TenantMember> members = memberRepository.findByTenantId(tenantId);
        if (members == null) {
            return counts;
        }
        for (TenantMember m : members) {
            if (m.getStatus() != MembershipStatus.ACTIVE) {
                continue;
            }
            if (m.getRole() == MembershipRole.OWNER) {
                counts.merge("SYSTEM:OWNER", 1, Integer::sum);
            } else if (m.getRole() == MembershipRole.ADMIN) {
                counts.merge("SYSTEM:ADMIN", 1, Integer::sum);
            } else if (m.getRole() == MembershipRole.CUSTOM && m.getCustomRole() != null) {
                counts.merge("CUSTOM:" + m.getCustomRole().getId(), 1, Integer::sum);
            } else if (m.getRole() == MembershipRole.AGENT || m.getRole() == MembershipRole.MEMBER) {
                counts.merge("SYSTEM:AGENT", 1, Integer::sum);
            }
        }
        return counts;
    }

    private CustomRoleResponse toResponse(TenantCustomRole role, int memberCount) {
        Map<String, Object> resolvedPermissions = role.getPermissions();
        String description = role.getDescription();

        if (role.isSystem()) {
            if ("SYS_OWNER".equals(role.getId())) {
                resolvedPermissions = roleDefaults.ownerPermissions();
                if (description == null || description.isBlank()) {
                    description = "Complete access to workspace settings, billing, security, and all conversations.";
                }
            } else if ("SYS_ADMIN".equals(role.getId())) {
                resolvedPermissions = roleDefaults.adminPermissions();
                if (description == null || description.isBlank()) {
                    description = "Manage teammates, teams, channels, automation, and all conversations (excludes billing).";
                }
            } else if ("SYS_AGENT".equals(role.getId())) {
                resolvedPermissions = roleDefaults.agentPermissions();
                if (description == null || description.isBlank()) {
                    description = "Standard support access for assigned & team conversations, internal notes, and knowledge drafts.";
                }
            }
        }

        return CustomRoleResponse.builder()
                .id(role.getId())
                .name(role.getName())
                .description(description)
                .permissions(resolvedPermissions)
                .memberCount(memberCount)
                .isSystem(role.isSystem())
                .createdAt(role.getCreatedAt())
                .build();
    }

    private String resolveRoleKey(TenantCustomRole role) {
        if (role.isSystem()) {
            if ("SYS_OWNER".equals(role.getId())) return "SYSTEM:OWNER";
            if ("SYS_ADMIN".equals(role.getId())) return "SYSTEM:ADMIN";
            if ("SYS_AGENT".equals(role.getId())) return "SYSTEM:AGENT";
            // Legacy system rows are deliberately hidden instead of being
            // classified from a mutable display name.
            return null;
        }
        return "CUSTOM:" + role.getId();
    }

    @Transactional
    public CustomRoleResponse createCustomRole(String tenantId, String callerId, CreateCustomRoleRequest request) {
        memberAccessService.requireTeamManager(tenantId, callerId);
        String trimmedName = request.getName() != null ? request.getName().trim() : "";
        if (customRoleRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedFalse(tenantId, trimmedName)
                || customRoleRepository.existsByTenantIdAndNameAndDeletedFalse(tenantId, trimmedName)) {
            throw new AppException(ErrorCode.ROLE_ALREADY_EXISTS);
        }

        TenantCustomRole role = TenantCustomRole.builder()
                .tenantId(tenantId)
                .name(trimmedName)
                .description(request.getDescription() != null ? request.getDescription().trim() : null)
                .permissions(request.getPermissions())
                .isSystem(false)
                .build();

        TenantCustomRole saved = customRoleRepository.save(role);

        return CustomRoleResponse.builder()
                .id(saved.getId())
                .name(saved.getName())
                .description(saved.getDescription())
                .permissions(saved.getPermissions())
                .memberCount(0)
                .isSystem(saved.isSystem())
                .createdAt(saved.getCreatedAt())
                .build();
    }

    @Transactional
    public void deleteCustomRole(String roleId, String callerId) {
        TenantCustomRole role = customRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
        if (role.isSystem()) {
            throw new AppException(ErrorCode.CANNOT_DELETE_SYSTEM_ROLE);
        }
        memberAccessService.requireTeamManager(role.getTenantId(), callerId);
        role.setDeleted(true);
        role.setDeletedAt(LocalDateTime.now());
        customRoleRepository.save(role);
        evictRoleMemberCaches(roleId);
    }

    @Transactional
    public CustomRoleResponse updateCustomRole(String roleId, String callerId, CreateCustomRoleRequest request) {
        TenantCustomRole role = customRoleRepository.findById(roleId)
                .filter(r -> !r.isDeleted())
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
        if (role.isSystem()) {
            throw new AppException(ErrorCode.CANNOT_EDIT_SYSTEM_ROLE);
        }
        memberAccessService.requireTeamManager(role.getTenantId(), callerId);

        String trimmedName = request.getName() != null ? request.getName().trim() : "";
        if (customRoleRepository.existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedFalse(
                role.getTenantId(), trimmedName, roleId)) {
            throw new AppException(ErrorCode.ROLE_ALREADY_EXISTS);
        }

        role.setName(trimmedName);
        role.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        if (request.getPermissions() != null) {
            role.setPermissions(request.getPermissions());
        }
        role.setUpdatedAt(LocalDateTime.now());
        TenantCustomRole updated = customRoleRepository.save(role);
        evictRoleMemberCaches(roleId);

        int activeCount = (int) memberRepository.findByCustomRole_Id(roleId).stream()
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .count();

        return CustomRoleResponse.builder()
                .id(updated.getId())
                .name(updated.getName())
                .description(updated.getDescription())
                .permissions(updated.getPermissions())
                .isSystem(updated.isSystem())
                .createdAt(updated.getCreatedAt())
                .memberCount(activeCount)
                .build();
    }

    private void evictRoleMemberCaches(String roleId) {
        List<TenantMember> members = memberRepository.findByCustomRole_Id(roleId);
        if (members == null) {
            return;
        }
        for (TenantMember member : members) {
            memberCacheEvictor.evictAfterCommit(member.getTenantId(), member.getUserId());
        }
    }
}
