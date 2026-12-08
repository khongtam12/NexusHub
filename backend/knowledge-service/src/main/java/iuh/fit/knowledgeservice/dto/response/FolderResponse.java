package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FolderResponse {
    private String id;
    private String tenantId;
    private String parentId;
    private String name;
    private String description;
    private String icon;
    private Integer sortOrder;
    private Integer depth;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
