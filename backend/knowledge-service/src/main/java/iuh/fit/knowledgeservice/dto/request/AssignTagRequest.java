package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// Mirror của taxonomy-service.dto.request.AssignTagRequest -- không share lib
// chéo service (đúng nguyên tắc soft-reference). entityType luôn truyền
// "KNOWLEDGE_CONTENT" (EntityType đã thêm ở taxonomy-service).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignTagRequest {
    private String entityType;
    private String entityId;
    private String createdBy;
}
