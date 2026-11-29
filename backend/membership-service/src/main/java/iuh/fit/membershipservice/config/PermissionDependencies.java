package iuh.fit.membershipservice.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Quan hệ cha/con giữa các permission: quyền con chỉ có hiệu lực khi có quyền cha.
 *
 * <p>Áp dụng lúc đọc quyền hiệu lực ({@link RoleDefaults#resolve}), nên mọi đường ghi
 * (member, invitation, custom role) và dữ liệu cũ đều tuân theo mà không cần migrate.
 * Nhờ vậy api-gateway chỉ cần kiểm tra quyền con.</p>
 *
 * <p>Cố ý chỉ khai báo nhóm Macros, không suy ra từ cờ {@code indented} của
 * {@link PermissionRegistry}, để không đổi hành vi của các module khác.</p>
 */
public final class PermissionDependencies {

    static final Map<String, String> CHILD_TO_PARENT = Map.of(
            "inbox:create_macros", "inbox:manage_shared_macros",
            "inbox:edit_macros", "inbox:manage_shared_macros",
            "inbox:delete_macros", "inbox:manage_shared_macros",
            "automation:manage_agent", "automation:view_settings",
            "automation:release_agent", "automation:view_settings",
            "automation:view_quality", "automation:view_settings",
            "outbound:send_emails", "outbound:bulk_message",
            "reports:export_csv", "reports:access");

    private static final Set<String> MODULES = CHILD_TO_PARENT.keySet().stream()
            .map(key -> key.substring(0, key.indexOf(':')))
            .collect(Collectors.toUnmodifiableSet());

    private PermissionDependencies() {
    }

    /**
     * Trả về bản permission đã bỏ các quyền con thiếu quyền cha. Không sửa map đầu vào
     * (có thể là dữ liệu của entity đang được quản lý). Trả lại chính map đầu vào nếu không có gì thay đổi.
     */
    public static Map<String, Object> normalize(Map<String, Object> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return permissions;
        }
        Map<String, Object> result = null;
        for (String moduleKey : MODULES) {
            if (!(permissions.get(moduleKey) instanceof Map<?, ?> module)) {
                continue;
            }
            if (!(module.get("granted") instanceof List<?> granted)) {
                continue;
            }
            Set<String> grantedKeys = granted.stream().map(String::valueOf).collect(Collectors.toSet());
            List<Object> kept = new ArrayList<>(granted.size());
            for (Object item : granted) {
                String parent = CHILD_TO_PARENT.get(String.valueOf(item));
                if (parent == null || grantedKeys.contains(parent)) {
                    kept.add(item);
                }
            }
            if (kept.size() == granted.size()) {
                continue;
            }
            if (result == null) {
                result = new LinkedHashMap<>(permissions);
            }
            Map<Object, Object> copy = new LinkedHashMap<>(module);
            copy.put("granted", List.copyOf(kept));
            result.put(moduleKey, copy);
        }
        return result == null ? permissions : result;
    }
}
