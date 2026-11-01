package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.dto.request.CreateCustomRoleRequest;
import iuh.fit.membershipservice.dto.response.CustomRoleResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CustomRoleService {
    private final TenantCustomRoleRepository customRoleRepository;
    private final MemberAccessService memberAccessService;

    public List<CustomRoleResponse> getCustomRolesByTenantId(String tenantId) {
        Map<String, CustomRoleResponse> uniqueRoles = new LinkedHashMap<>();

        customRoleRepository.findAllRolesForTenant(tenantId).forEach(r -> {
            String key = resolveRoleKey(r);
            uniqueRoles.putIfAbsent(key, toResponse(r));
        });

        return uniqueRoles.values().stream().toList();
    }

    private CustomRoleResponse toResponse(TenantCustomRole role) {
        return CustomRoleResponse.builder()
                .id(role.getId())
                .name(role.getName())
                .description(role.getDescription())
                .permissions(role.getPermissions())
                .memberCount(role.getMembers() != null ? role.getMembers().size() : 0)
                .isSystem(role.isSystem())
                .createdAt(role.getCreatedAt())
                .build();
    }

    private String resolveRoleKey(TenantCustomRole role) {
        if (role.isSystem()) {
            String nameUpper = role.getName() != null ? role.getName().trim().toUpperCase() : "";
            if ("SYS_OWNER".equals(role.getId()) || nameUpper.contains("OWNER")) return "SYSTEM:OWNER";
            if ("SYS_ADMIN".equals(role.getId()) || nameUpper.contains("ADMIN")) return "SYSTEM:ADMIN";
            if ("SYS_AGENT".equals(role.getId()) || nameUpper.contains("AGENT") || nameUpper.contains("TEAMMATE")) return "SYSTEM:AGENT";
            return "SYSTEM:" + (role.getName() != null ? role.getName().toUpperCase() : role.getId());
        }
        return "CUSTOM:" + role.getId();
    }

    @Transactional
    public CustomRoleResponse createCustomRole(String tenantId, String callerId, CreateCustomRoleRequest request) {
        memberAccessService.requireTeamManager(tenantId, callerId);
        if (customRoleRepository.existsByTenantIdAndNameAndDeletedFalse(tenantId, request.getName())) {
            throw new AppException(ErrorCode.ROLE_ALREADY_EXISTS);
        }

        TenantCustomRole role = TenantCustomRole.builder()
                .tenantId(tenantId)
                .name(request.getName())
                .description(request.getDescription())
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
    }

    @Transactional
    public CustomRoleResponse updateCustomRole(String roleId, CreateCustomRoleRequest request) {
        TenantCustomRole role = customRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
        role.setName(request.getName());
        role.setDescription(request.getDescription());
        if (request.getPermissions() != null) {
            role.setPermissions(request.getPermissions());
        }
        role.setUpdatedAt(LocalDateTime.now());
        TenantCustomRole updated = customRoleRepository.save(role);
        return CustomRoleResponse.builder()
                .id(updated.getId())
                .name(updated.getName())
                .description(updated.getDescription())
                .permissions(updated.getPermissions())
                .createdAt(updated.getCreatedAt())
                .memberCount(updated.getMembers() != null ? updated.getMembers().size() : 0)
                .build();
    }
}
