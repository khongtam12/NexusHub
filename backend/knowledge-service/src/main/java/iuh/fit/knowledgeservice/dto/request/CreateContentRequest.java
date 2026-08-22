package iuh.fit.knowledgeservice.dto.request;

import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ContentType;
import lombok.*;

import java.time.LocalDateTime;

// B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.5) -- `visibility` bỏ
// khỏi request công khai: trước đây frontend gán cứng "PUBLIC" cho cả 3
// loại content, khiến field này chỉ mô tả sai sự thật chứ không do người
// dùng chọn. Giờ KnowledgeContentService.createContent() tự suy nó từ
// `type` (PUBLIC_ARTICLE -> PUBLIC, còn lại -> INTERNAL).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateContentRequest {
    private String folderId;
    private ContentType type;
    private String title;
    private String body;
    private AuthorityLevel authorityLevel;
    private String locale;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
}
