package iuh.fit.knowledgeservice.dto.request;

import iuh.fit.knowledgeservice.model.AuthorityLevel;
import lombok.*;

import java.time.LocalDateTime;

// Partial update -- chỉ field khác null mới được áp dụng (giữ nguyên field
// còn lại). Không cho đổi `type`/`tenantId` sau khi tạo -- đổi loại nội dung
// là thao tác đủ lớn để coi như tạo mới, không phải sửa tại chỗ.
//
// B0.3 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- khuôn "field != null
// mới áp dụng" không có cách nào diễn đạt "đặt field về null" (chỉ 2 field
// nullable thật: folderId, effectiveTo). clearFolder/clearEffectiveTo là cờ
// đi kèm, đọc TRƯỚC field tương ứng trong KnowledgeContentService.updateContent().
//
// B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.5) -- không có `visibility`
// ở đây nữa: nó suy từ `type` lúc tạo và không đổi được sau đó (đổi `type`
// cũng không cho phép -- coi như tạo mới). Fin chỉ trả lời khách bằng nội dung
// PUBLIC đã bật finEnabled. Bật finEnabled không công khai tài liệu INTERNAL.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateContentRequest {
    private String folderId;
    private Boolean clearFolder;
    private String title;
    private String body;
    private AuthorityLevel authorityLevel;
    private Boolean finEnabled;
    private Boolean copilotEnabled;
    private Boolean helpcenterEnabled;
    private String locale;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
    private Boolean clearEffectiveTo;
}
