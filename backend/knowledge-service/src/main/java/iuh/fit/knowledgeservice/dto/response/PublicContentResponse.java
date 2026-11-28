package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicContentResponse {
    private String id;
    private String folderId;
    private String title;
    private String body;
    private String locale;
    private String translationGroupId;
    private LocalDateTime publishedAt;
    private LocalDateTime updatedAt;
    private String authorName;
    private String authorAvatarUrl;
    private String snippet;
}
