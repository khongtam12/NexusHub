package iuh.fit.knowledgeservice.dto.request;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import lombok.*;

// knowledge-epic6-external-sync-plan-v0.1.md §7 -- config theo connectorKind:
// PDF_UPLOAD: {"fileUrl": "..."} (client tự upload qua storage-service trước,
// gửi URL kết quả). WEBSITE_CRAWL: {"url": "..."}.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateSourceRequest {
    private ConnectorKind connectorKind;
    private String name;
    private String config;
    // Loại content sẽ tạo ra lúc sync -- không đổi được sau khi tạo (đúng
    // quy tắc UpdateContentRequest không cho đổi type). Mặc định
    // PUBLIC_ARTICLE nếu không truyền (trường hợp phổ biến nhất: import tài
    // liệu công khai).
    private ContentType contentType;
    // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1) -- folder
    // đích cho content sinh ra lúc sync lần đầu. Optional, null = không phân
    // loại (giữ đúng hành vi cũ nếu client không gửi).
    private String folderId;
    // Giai đoạn G1 -- optional, null coi như false (KnowledgeSourceService
    // .createSource() dùng Boolean.TRUE.equals(...)). Wrapper Boolean chứ
    // không phải boolean nguyên thuỷ để client không gửi field vẫn ra false
    // đúng ý, không phải lỗi thiếu field.
    private Boolean autoPublish;
    private Boolean defaultFinEnabled;
    private Boolean defaultCopilotEnabled;
    // Giai đoạn H1 -- bật auto-sync ngay lúc tạo. autoSyncEnabled=true bắt
    // buộc kèm syncIntervalMinutes (KnowledgeSourceService trả 400 nếu
    // thiếu): bật lịch mà không nói bao lâu một lần là cấu hình vô nghĩa.
    private Boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
}
