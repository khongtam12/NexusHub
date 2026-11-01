package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class AuthorizationService {

    private final RoleDefaults roleDefaults;

    public AuthorizationService(RoleDefaults roleDefaults) {
        this.roleDefaults = roleDefaults;
    }

    public boolean hasPermission(TenantMember member, String moduleKey, String actionKey) {
        if (member == null) {
            return false;
        }

        // 1. Owner luôn có toàn bộ quyền
        if (member.getRole() == MembershipRole.OWNER) {
            return true;
        }

        // 2. member.customPermissions -> customRole -> mặc định theo role (Admin/Agent)
        Map<String, Object> perms = roleDefaults.resolve(member);

        // 3. Module không khai báo được coi là NONE
        Object configObj = perms.get(moduleKey);
        if (configObj == null) {
            return false;
        }

        if (configObj instanceof Map<?, ?> moduleConfig) {
            Object accessLevel = moduleConfig.get("access");

            if ("NONE".equals(accessLevel) || "OFF".equals(accessLevel)) {
                return false; // Bị tắt quyền
            }
            if ("ALL".equals(accessLevel)) {
                return true;  // Cho phép toàn bộ
            }
            if ("SOME".equals(accessLevel)) {
                Object grantedList = moduleConfig.get("granted");
                if (grantedList instanceof List<?> list) {
                    return list.contains(actionKey);
                }
            }
        }

        return false;
    }
}
