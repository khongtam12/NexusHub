package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class AuthorizationService {

    public boolean hasPermission(TenantMember member, String moduleKey, String actionKey) {
        if (member == null) {
            return false;
        }

        // 1. Owner luôn có toàn bộ quyền
        if (member.getRole() == MembershipRole.OWNER) {
            return true;
        }

        // 2. Nếu không có customPermissions -> Dùng quyền mặc định của AGENT
        Map<String, Object> customPerms = member.getCustomPermissions();
        if ((customPerms == null || customPerms.isEmpty()) && member.getCustomRole() != null) {
            customPerms = member.getCustomRole().getPermissions();
        }
        if (customPerms == null || customPerms.isEmpty()) {
            customPerms = Map.of(
                    "conversation_access", Map.of("access", "ALL_CONVERSATIONS"),
                    "inbox", Map.of("access", "ALL"),
                    "knowledge", Map.of("access", "ALL"));
        }

        // 3. Đọc dữ liệu cài đặt từ JSON của Module đó
        Object configObj = customPerms.get(moduleKey);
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
