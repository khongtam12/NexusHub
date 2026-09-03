package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// Giai đoạn C2 (knowledge-w1-master-execution-plan-v1.0.md, N7) --
// name/config/folderId sửa được sau khi tạo (trước đó gõ sai URL = phải xoá
// tạo lại). KHÔNG có contentType -- nhất quán luật của UpdateContentRequest:
// `type` không đổi được sau khi tạo, đổi loại content sinh ra là thao tác đủ
// lớn để coi như tạo source mới.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSourceRequest {
    private String name;
    private String config;
    private String folderId;
    private Boolean clearFolder;
    // Giai đoạn G1 -- khuôn "field != null mới áp dụng" giống các field
    // khác ở trên, không cần cờ clear riêng (không có ý nghĩa "đặt về
    // null" cho boolean, chỉ có true/false).
    private Boolean autoPublish;
    private Boolean defaultFinEnabled;
    private Boolean defaultCopilotEnabled;
    // Giai đoạn H1 -- cùng khuôn "null = không đụng tới". Tắt auto-sync
    // (false) cũng xoá luôn nextSyncAt, xem
    // KnowledgeSourceService.applyAutoSyncSettings().
    private Boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
}
