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
import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomRoleService {
    private final TenantCustomRoleRepository customRoleRepository;

    public List<CustomRoleResponse> getCustomRolesByTenantId(String tenantId) {

        return customRoleRepository.findAllRolesForTenant(tenantId).stream()
                .map(r -> CustomRoleResponse.builder()
                        .id(r.getId())
                        .name(r.getName())
                        .description(r.getDescription())
                        .permissions(r.getPermissions())
                        .memberCount(r.getMembers() != null ? r.getMembers().size() : 0)
                        .isSystem(r.isSystem())
                        .createdAt(r.getCreatedAt())
                        .build())
                .toList();
    }

    @Transactional
    public CustomRoleResponse createCustomRole(String tenantId, CreateCustomRoleRequest request) {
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
    public void deleteCustomRole(String roleId) {
        TenantCustomRole role = customRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.ROLE_NOT_FOUND));
        if (role.isSystem()) {
            throw new AppException(ErrorCode.CANNOT_DELETE_SYSTEM_ROLE);
        }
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
