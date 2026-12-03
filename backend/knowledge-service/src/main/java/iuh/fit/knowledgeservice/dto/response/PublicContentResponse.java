package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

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
    /** The original upload when the article was created from a file; Help Center shows it instead of body. */
    private PublicFileInfo originalFile;
    /** Files attached in the published version, keyed for the attachment links in {@code body}. */
    private List<PublicFileInfo> attachments;
}
