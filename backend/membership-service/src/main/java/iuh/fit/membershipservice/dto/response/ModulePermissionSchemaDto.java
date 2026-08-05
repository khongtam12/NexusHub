package iuh.fit.membershipservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ModulePermissionSchemaDto {
    private String key;             // VD: "copilot", "settings", "conversation_access"
    private String name;            // Tên hiển thị UI: "AI Copilot", "Settings"
    private String description;     // Mô tả ngắn
    private String icon;            // Icon name: "settings", "lock", "inbox", etc.
    private String controlType;     // "BOOLEAN", "SCOPE_SELECT", "CHECKBOX_LIST"
    private List<OptionDto> options;// Các lựa chọn (VD: ALL, SOME, NONE)
    private List<PermissionItemDto> permissions; // Danh sách permissions dạng checkbox

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    public static class OptionDto {
        private String value;       // Giá trị lưu DB
        private String label;       // Nhãn hiển thị UI
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    public static class PermissionItemDto {
        private String key;         // VD: "settings:general"
        private String label;       // VD: "Can manage general and security settings"
        private String category;    // VD: "Conversations", "Views", "Phone", "Macros"
        private Boolean indented;   // true nếu là Child Permission (thụt lề icon └)
        private Boolean liteAllowed;// true nếu quyền này tương thích với Lite Seat

        public PermissionItemDto(String key, String label, String category, Boolean indented) {
            this(key, label, category, indented, false);
        }

        public PermissionItemDto(String key, String label) {
            this(key, label, null, false, false);
        }
    }
}
