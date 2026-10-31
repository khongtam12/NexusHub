package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Idempotently creates and reconciles the three canonical system roles.
 * This keeps a freshly cloned environment reproducible without manual SQL.
 */
@Component
@RequiredArgsConstructor
public class SystemRoleBootstrap implements ApplicationRunner {

    private final TenantCustomRoleRepository repository;
    private final RoleDefaults roleDefaults;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        upsert("SYS_OWNER", "Owner", "Full workspace access", roleDefaults.ownerPermissions());
        upsert("SYS_ADMIN", "Admin", "Workspace administration without billing controls", roleDefaults.adminPermissions());
        upsert("SYS_AGENT", "Agent / Teammate", "Customer support and knowledge drafting", roleDefaults.agentPermissions());
    }

    private void upsert(String id, String name, String description, Map<String, Object> permissions) {
        TenantCustomRole role = repository.findById(id).orElseGet(() -> TenantCustomRole.builder()
                .id(id)
                .tenantId(null)
                .isSystem(true)
                .build());
        role.setName(name);
        role.setDescription(description);
        role.setPermissions(permissions);
        role.setSystem(true);
        role.setDeleted(false);
        role.setDeletedAt(null);
        role.setUpdatedAt(LocalDateTime.now());
        repository.save(role);
    }
}
