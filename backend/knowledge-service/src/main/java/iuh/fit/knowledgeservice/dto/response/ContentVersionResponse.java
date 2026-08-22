package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentVersionResponse {
    private String id;
    private String contentId;
    private String titleSnapshot;
    private String bodySnapshot;
    private ContentStatus statusSnapshot;
    // null = version cũ trước B0, luôn là PUBLISH (xem KnowledgeContentVersion.triggerType).
    private VersionTrigger triggerType;
    private String editedBy;
    private LocalDateTime createdAt;
}
